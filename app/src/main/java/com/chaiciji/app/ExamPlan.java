package com.chaiciji.app;

/** Local calendar dates, independent of instant/time-zone and of the saved manual goal. */
final class ExamPlan {
    static final String[] POOLS={"全部","四级","六级新增"};
    final int pool,reserve;
    final long exam;
    ExamPlan(int pool,long exam,int reserve){
        this.pool=pool;this.exam=exam;this.reserve=reserve;
    }
    static ExamPlan start(int pool,long exam,int reserve,long today){
        return revise(null,pool,exam,reserve,today);
    }
    static ExamPlan revise(ExamPlan previous,int pool,long exam,int reserve,long today){
        if(pool<0 || pool>=POOLS.length || exam<=today || reserve<0)
            throw new IllegalArgumentException("请选择未来的考试日期和有效的复习天数");
        // Only a new schedule needs at least one learning day. Keeping the same
        // dates during the revision period must not turn today into a learning day.
        boolean sameDates=previous!=null && previous.exam==exam && previous.reserve==reserve;
        return new ExamPlan(pool,exam,sameDates?reserve:(int)Math.min(reserve,exam-today-1));
    }
    boolean active(long day){return day<=exam;}
    long days(long day){return Math.max(0,exam-reserve-day);}
    int target(long day,int remaining,int learnedToday){
        long days=days(day);
        // Include today's first ratings to reconstruct the pool at the start of this day.
        return days==0?0:(int)((remaining+learnedToday+days-1)/days);
    }
}
