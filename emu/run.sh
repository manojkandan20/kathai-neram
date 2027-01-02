set -x
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -n $(adb shell cmd package resolve-activity --brief com.manojkandan.kathaineram | tail -1)
sleep 12
P=$(adb shell pidof com.manojkandan.kathaineram | tr -d '\r'); echo "PID $P"
adb forward tcp:9222 localabstract:webview_devtools_remote_$P
timeout 600 node emu/t.mjs
adb logcat -d -s AndroidRuntime:E | tail -40
