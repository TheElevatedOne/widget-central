#!/usr/bin/env bash
# Renders the widget with the unit tests and copies the pictures the launcher shows in its
# widget list into the resources. Run it after changing how the widget is drawn.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
(cd "$root/android" && ./gradlew -q :app:testDebugUnitTest --tests 'red.elevated.widgetcentral.RenderTest')
for kind in central clock date music weather; do
    cp "$root/android/app/build/previews/picker_$kind.png" "$root/android/app/src/main/res/drawable-nodpi/preview_$kind.png"
done
echo "Updated android/app/src/main/res/drawable-nodpi/preview_*.png"
