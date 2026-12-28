package io.local.fcmguardian;
import android.os.ParcelFileDescriptor;
interface IGuard {
    void destroy() = 16777114;
    String inspect() = 1;
    String pulse() = 2;
    String monitor(boolean enabled) = 3;
    String status() = 4;
    String protect(boolean enabled) = 5;
    String refresh() = 6;
    void attach(in ParcelFileDescriptor log) = 7;
    String checkApps(in String[] packages) = 8;
    String standalone(boolean enabled) = 9;
    String baseline() = 10;
    void configureMorning(boolean enabled, in int[] times, int startMinute, int delayMinutes, boolean checkWake) = 11;
    boolean wakeMorning() = 12;
    void restored() = 13;
    oneway void screenOn() = 14;
}
