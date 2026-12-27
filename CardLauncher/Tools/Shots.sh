#!/bin/sh
# Opens the main pages on the phone and joins the pictures. Only touches the launcher's own window.
A=$(command -v adb || ls "$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe")
S=App/build/Shots; mkdir -p $S; rm -f $S/*.png
front() { timeout 8 "$A" shell "dumpsys window | grep mCurrentFocus" | grep -q cardlauncher; }
shot() { front || { echo "launcher not in front at $1"; exit 1; }; timeout 10 "$A" exec-out screencap -p > $S/$1.png; }
tap() { front || { echo "launcher not in front before tap"; exit 1; }; timeout 8 "$A" shell "input tap $1 $2"; sleep 0.8; }
back() { front && timeout 8 "$A" shell "input keyevent 4"; sleep 0.6; }
timeout 15 "$A" shell am start -W -n com.local.cardlauncher/.HomeActivity | grep -E 'LaunchState|TotalTime'
sleep 1; shot 1Home
tap 540 2230; shot 2Categories
tap 880 2230; shot 3AllApps; back
tap 200 2230; tap 985 155; shot 4Settings; back
tap 245 700; shot 5Status; back
timeout 8 "$A" logcat -d -b crash | grep -A12 cardlauncher | tail -20
python -c "
from PIL import Image;import glob
f=sorted(glob.glob('$S/*.png'));w=Image.new('RGB',(560*3,1250*((len(f)+2)//3)))
for i,n in enumerate(f): w.paste(Image.open(n).convert('RGB').resize((550,1228)),(560*(i%3),1250*(i//3)))
w.save('$S/All.png')"
