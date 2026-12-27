"""Writes the train-by-train timetable of the Purple and Green lines into App/src/main/assets/metro_data.json.

Usage: python -I Tools/BuildTrainSchedule.py <unzipped gtfs/bmrcl.zip> <schedule folder> <metro_data.json> <dataVersion> <publishedAt>

Input: https://github.com/Vonter/bmrcl-gtfs (ODbL 1.0). Its `schedule` folder is a transcription of the timetables on
https://www.bmrc.co.in/metro-timings/ and gives the departures. Only the running times between stations come from its
GTFS feed: the feed's own trips leave out some whole-line trains, among them the last train from Whitefield.
"""
import collections
import csv
import json
import os
import sys

LINES = ("PURPLE", "GREEN")
DIRECTIONS = {"0": "TOWARDS_END", "1": "TOWARDS_START"}
DAYS = ("monday", "weekday", "saturday", "sunday")
MIN_GAP_SECONDS = 90
# The app's station code where it differs from the feed.
CODE_FIXES = {"BRCS": "SRCS"}


def readTable(folder, name):
    with open(f"{folder}/{name}.txt", encoding="utf-8-sig", newline="") as file:
        yield from csv.DictReader(file)


def toSeconds(clock):
    hours, minutes, seconds = (int(part) for part in clock.split(":"))
    return hours * 3600 + minutes * 60 + seconds


def toClock(second):
    text = f"{second // 3600:02d}:{second // 60 % 60:02d}"
    return text if second % 60 == 0 else f"{text}:{second % 60:02d}"


def readRunningTimes(folder):
    """Per line and direction: [code, arrive, depart] in seconds after leaving the terminal, from a whole-line trip."""
    trips = {row["trip_id"]: row for row in readTable(folder, "trips") if row["route_id"] in LINES}
    calls = collections.defaultdict(list)
    for row in readTable(folder, "stop_times"):
        if row["trip_id"] in trips:
            code = row["stop_id"].split("_")[0]
            calls[row["trip_id"]].append((int(row["stop_sequence"]), CODE_FIXES.get(code, code),
                                          toSeconds(row["arrival_time"]), toSeconds(row["departure_time"])))
    result = {}
    for tripId, stops in sorted(calls.items()):
        stops.sort()
        key = (trips[tripId]["route_id"], DIRECTIONS[trips[tripId]["direction_id"]])
        if len(stops) > len(result.get(key, [])):
            start = stops[0][3]
            result[key] = [[code, max(arrive - start, 0), depart - start] for _, code, arrive, depart in stops]
    for stops in result.values():
        stops[-1][2] = stops[-1][1]
    return result


def clockToSeconds(clock):
    return toSeconds(clock + ":00")


def expandBands(bands):
    """Departures of a terminal: evenly spaced in each band, on the published start and end of every band."""
    departures = set()
    for band in bands:
        start, end = clockToSeconds(band["start"]), clockToSeconds(band["end"])
        count = max(1, round((end - start) / (float(band["headway"]) * 60)))
        departures.update(round(start + (end - start) * index / count) for index in range(count + 1))
    return sorted(departures)


def buildDay(document, corrections, stops):
    """All trains of one line, direction and day as {(from, to): [departure second]}."""
    codes = [stop[0] for stop in stops]
    times = {code: (arrive, depart) for code, arrive, depart in stops}
    first, last = codes[0], codes[-1]
    services = collections.defaultdict(list)

    def callsAt(code):
        """Seconds at which trains that go on from [code] are there."""
        return sorted(
            departure + (0 if start == code else times[code][0] - times[start][1])
            for (start, end), departures in services.items()
            if codes.index(start) <= codes.index(code) < codes.index(end)
            for departure in departures
        )

    def isThisWay(start, end):
        return codes.index(start) < codes.index(end)

    bandGroups = [group for group in document["frequency"] if isThisWay(group["from"], group["toward"])]
    services[(first, last)] = [second for group in bandGroups if group["from"] == first for second in expandBands(group["bands"])]

    # Short trips with an exact published time. One that would run into a whole-line train is that train.
    removed = {(trip["from"], trip["to"], time) for trip in corrections.get("remove_trips", []) for time in trip["times"]}
    wholeLine = {code: callsAt(code) for code in codes[:-1]}
    for trip in document["trips"] + corrections.get("add_trips", []):
        if not isThisWay(trip["from"], trip["to"]):
            continue
        for time in trip["times"]:
            second = clockToSeconds(time)
            isDuplicate = any(abs(second - other) < MIN_GAP_SECONDS for other in wholeLine[trip["from"]])
            if not isDuplicate and (trip["from"], trip["to"], time) not in removed:
                services[(trip["from"], trip["to"])].append(second)

    # Peak bands of a station part-way give the headway of all trains there, so short trips fill the gaps between
    # the trains that already pass. The station furthest up the line goes first: its trains also serve the others.
    for group in sorted((g for g in bandGroups if g["from"] != first), key=lambda g: codes.index(g["from"])):
        for band in group["bands"]:
            headway = float(band["headway"]) * 60
            start, end = clockToSeconds(band["start"]), clockToSeconds(band["end"])
            passing = callsAt(group["from"])
            for before, after in zip(passing, passing[1:]):
                count = round((after - before) / headway)
                for index in range(1, count):
                    second = round(before + (after - before) * index / count)
                    if start - MIN_GAP_SECONDS <= second <= end + MIN_GAP_SECONDS:
                        services[(group["from"], group["toward"])].append(second)
    return {ends: sorted(departures) for ends, departures in services.items() if departures}


def buildTrains(feedFolder, scheduleFolder):
    trains = {line: {} for line in LINES}
    for (line, direction), stops in sorted(readRunningTimes(feedFolder).items(), key=lambda item: (LINES.index(item[0][0]), item[0][1])):
        days = {}
        for day in DAYS:
            with open(f"{scheduleFolder}/{day}-{line}.json", encoding="utf-8") as file:
                document = json.load(file)
            correctionPath = f"{scheduleFolder}/{day}-{line}-manual-corrections.json"
            corrections = {}
            if os.path.exists(correctionPath):
                with open(correctionPath, encoding="utf-8") as file:
                    corrections = json.load(file)
            days[day] = [
                {"from": ends[0], "to": ends[1], "departures": [toClock(second) for second in departures]}
                for ends, departures in sorted(buildDay(document, corrections, stops).items(), key=lambda item: -len(item[1]))
            ]
        trains[line][direction] = {"stops": stops, "days": days}
    return trains


def main():
    feedFolder, scheduleFolder, target, version, publishedAt = sys.argv[1:6]
    with open(target, encoding="utf-8") as file:
        document = json.load(file)
    document["dataVersion"] = int(version)
    document["publishedAt"] = publishedAt
    document["source"] = "BMRCL timetable, via github.com/Vonter/bmrcl-gtfs (ODbL 1.0)"
    document["timetable"].pop("trains", None)
    text = json.dumps(document, indent=2, ensure_ascii=False)
    # The trains go in without line breaks: they are long lists that nobody edits by hand.
    trains = json.dumps(buildTrains(feedFolder, scheduleFolder), separators=(",", ":"))
    marker = '"timetable": {'
    text = text.replace(marker, f'{marker}\n    "trains": {trains},', 1)
    json.loads(text)
    with open(target, "w", encoding="utf-8", newline="\n") as file:
        file.write(text + "\n")


main()
