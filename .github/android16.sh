# TEMPORARY (to be undone)
adb install -r $(find a16-apk -name '*.apk' | head -1); bash tools/keys.sh a16- | tee android16-keys.txt; exit ${PIPESTATUS[0]}
