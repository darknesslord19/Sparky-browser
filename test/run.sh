#!/bin/sh
set -e
out=$(mktemp -d)
javac -encoding UTF-8 -d "$out" tv/src/main/java/com/darkness/sparkytv/M3u.java tv/src/main/java/com/darkness/sparkytv/Server.java \
  link/src/main/java/com/darkness/sparkylink/Lines.java test/*.java
java -cp "$out" com.darkness.sparkytv.Tests
