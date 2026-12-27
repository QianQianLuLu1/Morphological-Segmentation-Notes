package com.chaiciji.app;

import org.junit.Test;
import java.time.*;
import static org.junit.Assert.*;

public class ReminderTimeTest {
    private ZonedDateTime next(String now,int minutes,String region){
        ZoneId zone=ZoneId.of(region);
        long ts=Instant.parse(now).toEpochMilli();
        return Instant.ofEpochMilli(ReminderTime.next(ts,zone,minutes)).atZone(zone);
    }
    @Test public void morningsAndPassedTimesAreBasedOnLocalDates(){
        assertEquals("2026-12-28T08:00+08:00[Asia/Shanghai]",next("2026-12-27T00:00:00Z",480,"Asia/Shanghai").toString());
        assertEquals(27,next("2026-12-26T23:59:59Z",480,"Asia/Shanghai").getDayOfMonth());
        assertEquals(26,next("2026-12-27T00:00:00Z",1200,"America/New_York").getDayOfMonth());
        assertThrows(IllegalArgumentException.class,()->next("2026-12-27T00:00:00Z",1440,"Asia/Shanghai"));
    }
    @Test public void daylightTransitionsDoNotDuplicateOrSkipTheNextLocalDay(){
        assertEquals(3,next("2026-03-08T05:00:00Z",150,"America/New_York").getHour());
        assertEquals(2,next("2026-11-01T06:00:00Z",90,"America/New_York").getDayOfMonth());
    }
    @Test public void noDelayedReminderAfterCompletionOrOnAnotherDate(){
        assertTrue(ReminderTime.due(true,true,false,28,28,27));
        assertFalse(ReminderTime.due(true,true,true,28,28,27));
        assertFalse(ReminderTime.due(true,true,false,27,28,26));
        assertFalse(ReminderTime.due(true,true,false,28,28,28));
        assertFalse(ReminderTime.due(false,true,false,28,28,27));
        assertFalse(ReminderTime.due(true,false,false,28,28,27));
    }
}
