#!/bin/sh
set -e
out=$(mktemp -d)
javac -encoding UTF-8 -d "$out" tv/src/main/java/com/darkness/sparkytv/M3u.java tv/src/main/java/com/darkness/sparkytv/Art.java tv/src/main/java/com/darkness/sparkytv/Commands.java tv/src/main/java/com/darkness/sparkytv/Resume.java tv/src/main/java/com/darkness/sparkytv/Server.java \
  link/src/main/java/com/darkness/sparkylink/Lines.java test/*.java
java -cp "$out" com.darkness.sparkytv.Tests
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$out" com.darkness.sparkytv.ArtTest
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$out" com.darkness.sparkytv.CommandsTest
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$out" com.darkness.sparkytv.ResumeTest
