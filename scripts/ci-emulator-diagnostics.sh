#!/bin/bash
# Run on the CI emulator after a screen test failed: what had the focus, did anything not respond, a screenshot.
echo "===== EMULATOR DIAGNOSTICS ====="
echo "--- focus ---"
adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp|mInputMethodTarget" | head -5
echo "--- ANR / crashes / dialogs in the log ---"
adb logcat -d -b all 2>/dev/null | grep -E "ANR in|am_anr|not responding|FATAL EXCEPTION|Application Not Responding|immersive|ImmersiveModeConfirmation" | tail -30
echo "--- load ---"
adb shell dumpsys cpuinfo 2>/dev/null | head -6
mkdir -p app/build
adb exec-out screencap -p > app/build/ci-screen.png 2>/dev/null && echo "screenshot saved (artifact android-test-reports)"
echo "===== END DIAGNOSTICS ====="
