"""HydroPulse Phase 2: office water reminders by email / chat webhook with one-click log links.

Run:  uvicorn HydroPulseServer:app --host 0.0.0.0 --port 8000
Every 30 minutes during office hours, each user still below their goal gets a message with
links such as  {BASE_URL}/log?ml=180&token=...  that log water in one click.
"""
import csv
import io
import json
import os
import secrets
import smtplib
import sqlite3
import time
import urllib.request
from contextlib import asynccontextmanager
from datetime import date, datetime
from email.message import EmailMessage
from html import escape

from apscheduler.schedulers.background import BackgroundScheduler
from fastapi import FastAPI, Header, HTTPException, Query
from fastapi.responses import HTMLResponse, PlainTextResponse
from pydantic import BaseModel

DB_PATH = os.getenv("HP_DB", "HydroPulseServer.db")
BASE_URL = os.getenv("HP_BASE_URL", "http://localhost:8000").rstrip("/")
ADMIN_KEY = os.getenv("HP_ADMIN_KEY", "")
OFFICE_START = int(os.getenv("HP_OFFICE_START", "9"))
OFFICE_END = int(os.getenv("HP_OFFICE_END", "18"))
OFFICE_DAYS = os.getenv("HP_OFFICE_DAYS", "mon-fri")
SMTP_HOST = os.getenv("SMTP_HOST", "")
SMTP_PORT = int(os.getenv("SMTP_PORT", "587"))
SMTP_USER = os.getenv("SMTP_USER", "")
SMTP_PASS = os.getenv("SMTP_PASS", "")
SMTP_FROM = os.getenv("SMTP_FROM", SMTP_USER)
QUICK_AMOUNTS = (180, 250, 500)
SNOOZE_MINUTES = 30


def connect() -> sqlite3.Connection:
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    return conn


def initDb() -> None:
    with connect() as conn:
        conn.executescript(
            """
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY, name TEXT NOT NULL, email TEXT, webhookUrl TEXT,
                weightKg REAL NOT NULL DEFAULT 70, token TEXT UNIQUE NOT NULL,
                active INTEGER NOT NULL DEFAULT 1, snoozeUntil REAL NOT NULL DEFAULT 0);
            CREATE TABLE IF NOT EXISTS waterLog (
                id INTEGER PRIMARY KEY, userId INTEGER NOT NULL REFERENCES users(id),
                date TEXT NOT NULL, ts REAL NOT NULL, ml INTEGER NOT NULL, source TEXT NOT NULL);
            CREATE INDEX IF NOT EXISTS waterLogUserDate ON waterLog(userId, date);
            """
        )


def goalMl(weightKg: float) -> int:
    """Same rule as the app: weight x 33 ml, clamped to 1800-4000 ml."""
    return max(1800, min(4000, round(weightKg * 33)))


def userByToken(conn: sqlite3.Connection, token: str) -> sqlite3.Row:
    user = conn.execute("SELECT * FROM users WHERE token = ? AND active = 1", (token,)).fetchone()
    if user is None:
        raise HTTPException(status_code=404, detail="Unknown or inactive token")
    return user


def todayTotal(conn: sqlite3.Connection, userId: int) -> int:
    row = conn.execute(
        "SELECT COALESCE(SUM(ml), 0) FROM waterLog WHERE userId = ? AND date = ?", (userId, date.today().isoformat())
    ).fetchone()
    return int(row[0])


def links(token: str) -> dict:
    result = {f"+{ml} ml": f"{BASE_URL}/log?ml={ml}&token={token}" for ml in QUICK_AMOUNTS}
    result[f"Snooze {SNOOZE_MINUTES}m"] = f"{BASE_URL}/snooze?token={token}"
    return result


def sendEmail(to: str, subject: str, text: str, html: str) -> None:
    message = EmailMessage()
    message["Subject"], message["From"], message["To"] = subject, SMTP_FROM, to
    message.set_content(text)
    message.add_alternative(html, subtype="html")
    with smtplib.SMTP(SMTP_HOST, SMTP_PORT, timeout=20) as smtp:
        smtp.starttls()
        if SMTP_USER:
            smtp.login(SMTP_USER, SMTP_PASS)
        smtp.send_message(message)


def sendWebhook(url: str, text: str) -> None:
    """{"text": ...} is accepted by Slack, Google Chat and Microsoft Teams incoming webhooks."""
    request = urllib.request.Request(
        url, data=json.dumps({"text": text}).encode(), headers={"Content-Type": "application/json"}
    )
    urllib.request.urlopen(request, timeout=20).close()


def remindAll() -> None:
    with connect() as conn:
        users = conn.execute("SELECT * FROM users WHERE active = 1 AND snoozeUntil < ?", (time.time(),)).fetchall()
        for user in users:
            total, goal = todayTotal(conn, user["id"]), goalMl(user["weightKg"])
            if total >= goal:
                continue
            quick = links(user["token"])
            status = f"{total / 1000:.2f} L of {goal / 1000:.2f} L today"
            text = f"Hi {user['name']}, time for water. {status}.\n" + "\n".join(f"{k}: {v}" for k, v in quick.items())
            html = (
                f"<p>Hi {escape(user['name'])}, time for water. <b>{status}</b>.</p><p>"
                + " &nbsp; ".join(f"<a href='{escape(v)}'>{escape(k)}</a>" for k, v in quick.items())
                + "</p>"
            )
            try:
                if user["email"] and SMTP_HOST:
                    sendEmail(user["email"], "HydroPulse: time to drink water", text, html)
                if user["webhookUrl"]:
                    sendWebhook(user["webhookUrl"], text)
            except Exception as error:  # One failing user must not stop the others.
                print(f"Reminder to user {user['id']} failed: {error}")


@asynccontextmanager
async def lifespan(_: FastAPI):
    initDb()
    scheduler = BackgroundScheduler()
    scheduler.add_job(
        remindAll, "cron", day_of_week=OFFICE_DAYS, hour=f"{OFFICE_START}-{OFFICE_END - 1}", minute="0,30"
    )
    scheduler.start()
    yield
    scheduler.shutdown()


app = FastAPI(title="HydroPulse office reminders", lifespan=lifespan)


class NewUser(BaseModel):
    name: str
    email: str | None = None
    webhookUrl: str | None = None
    weightKg: float = 70


@app.post("/users")
def createUser(body: NewUser, xAdminKey: str = Header(default="", alias="X-Admin-Key")) -> dict:
    if not ADMIN_KEY or not secrets.compare_digest(xAdminKey, ADMIN_KEY):
        raise HTTPException(status_code=403, detail="Set HP_ADMIN_KEY and send it as X-Admin-Key")
    token = secrets.token_urlsafe(18)
    with connect() as conn:
        conn.execute(
            "INSERT INTO users (name, email, webhookUrl, weightKg, token) VALUES (?, ?, ?, ?, ?)",
            (body.name, body.email, body.webhookUrl, body.weightKg, token),
        )
    return {"token": token, "goalMl": goalMl(body.weightKg), "links": links(token)}


@app.get("/log", response_class=HTMLResponse)
def logWater(token: str, ml: int = Query(ge=1, le=2000)) -> str:
    with connect() as conn:
        user = userByToken(conn, token)
        conn.execute(
            "INSERT INTO waterLog (userId, date, ts, ml, source) VALUES (?, ?, ?, ?, 'link')",
            (user["id"], date.today().isoformat(), time.time(), ml),
        )
        total, goal = todayTotal(conn, user["id"]), goalMl(user["weightKg"])
    quick = " ".join(f"<a href='{escape(v)}'>{escape(k)}</a>" for k, v in links(token).items())
    return (
        "<html><body style='font-family:sans-serif;padding:24px'>"
        f"<h2 style='color:#0A6CB4'>Logged {ml} ml</h2>"
        f"<p>Today: <b>{total / 1000:.2f} L</b> of {goal / 1000:.2f} L ({total * 100 // goal}%)</p>"
        f"<p>{quick}</p></body></html>"
    )


@app.get("/snooze", response_class=HTMLResponse)
def snooze(token: str) -> str:
    with connect() as conn:
        user = userByToken(conn, token)
        conn.execute("UPDATE users SET snoozeUntil = ? WHERE id = ?", (time.time() + SNOOZE_MINUTES * 60, user["id"]))
    return f"<html><body style='font-family:sans-serif;padding:24px'><h2>Snoozed for {SNOOZE_MINUTES} minutes</h2></body></html>"


@app.get("/today")
def today(token: str) -> dict:
    with connect() as conn:
        user = userByToken(conn, token)
        total, goal = todayTotal(conn, user["id"]), goalMl(user["weightKg"])
    return {"date": date.today().isoformat(), "totalMl": total, "goalMl": goal, "percent": total * 100 // goal}


@app.get("/export.csv", response_class=PlainTextResponse)
def exportCsv(token: str) -> PlainTextResponse:
    with connect() as conn:
        user = userByToken(conn, token)
        rows = conn.execute("SELECT date, ts, ml, source FROM waterLog WHERE userId = ? ORDER BY ts", (user["id"],)).fetchall()
    out = io.StringIO()
    writer = csv.writer(out)
    writer.writerow(["Date", "Time", "ml", "Source"])
    for row in rows:
        writer.writerow([row["date"], datetime.fromtimestamp(row["ts"]).strftime("%H:%M"), row["ml"], row["source"]])
    return PlainTextResponse(out.getvalue(), media_type="text/csv", headers={"Content-Disposition": "attachment; filename=hydropulse_water.csv"})
