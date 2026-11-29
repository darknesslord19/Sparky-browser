package com.darkness.sparkytv;

public class CommandsTest {
    static int count;
    static void is(String in, long expected) {
        count++;
        if (Commands.seekTarget(in) != expected) throw new AssertionError(in);
    }
    public static void main(String[] args) {
        is("seek:0", 0); is("seek:90000", 90000); is("seek:9999999999", 9999999999L);
        is("seek:", -1); is("seek:-5", -1); is("seek:1.5", -1); is("seek:99999999999", -1); is("play", -1);
        System.out.println("Tamam: " + count + " komut kontrolü");
    }
}
