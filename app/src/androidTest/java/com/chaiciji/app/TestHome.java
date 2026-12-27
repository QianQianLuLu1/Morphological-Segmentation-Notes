package com.chaiciji.app;

import android.content.SharedPreferences;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.rules.ExternalResource;

/** Isolate tests for a particular tab from another test's last committed study session. */
public final class TestHome extends ExternalResource {
    private final int choice;
    private SharedPreferences p;
    private int old,draw;
    public TestHome(int choice){this.choice=choice;}
    @Override protected void before(){
        p=InstrumentationRegistry.getInstrumentation().getTargetContext().getSharedPreferences("preferences",0);
        old=p.getInt("startup",-1);draw=p.getInt("drawBook",-1);
        p.edit().putInt("startup",choice).putInt("drawBook",0).apply();
    }
    @Override protected void after(){
        SharedPreferences.Editor editor=p.edit().putInt("startup",old);
        if(draw==-1)editor.remove("drawBook");else editor.putInt("drawBook",draw);
        editor.apply();
    }
}
