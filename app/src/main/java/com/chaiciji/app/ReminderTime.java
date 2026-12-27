package com.chaiciji.app;

import java.time.*;

final class ReminderTime {
    private ReminderTime(){}
    static long next(long now,ZoneId zone,int minutes){
        if(minutes<0 || minutes>=24*60)throw new IllegalArgumentException();
        ZonedDateTime current=Instant.ofEpochMilli(now).atZone(zone);
        LocalDate day=current.toLocalDate();
        LocalTime time=LocalTime.of(minutes/60,minutes%60);
        // Resolve each local date separately. A day may have 23 or 25 hours.
        ZonedDateTime trigger=day.atTime(time).atZone(zone);
        if(!trigger.isAfter(current))trigger=day.plusDays(1).atTime(time).atZone(zone);
        return trigger.toInstant().toEpochMilli();
    }
    static boolean due(boolean enabled,boolean allowed,boolean checked,long intended,long today,long lastDay){
        return enabled && allowed && !checked && intended==today && lastDay!=today;
    }
}
