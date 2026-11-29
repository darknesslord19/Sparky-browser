package com.darkness.sparkytv;

/** Telefon kumandasından gelen, değer taşıyan komutlar. */
final class Commands {
    /** "seek:90000" → 90000 ms; geçersizse -1. */
    static long seekTarget(String command) {
        return command.matches("seek:\\d{1,10}") ? Long.parseLong(command.substring(5)) : -1;
    }
}
