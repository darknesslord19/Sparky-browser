#!/bin/sh
# Android gerektirmeyen kontroller.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -encoding UTF-8 -d "$out" app/src/main/java/com/darkness/sparkybrowser/LinkBook.java test/LinkBookTest.java
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$out" com.darkness.sparkybrowser.LinkBookTest
rm -rf "$out"
