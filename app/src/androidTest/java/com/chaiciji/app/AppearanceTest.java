package com.chaiciji.app;

import android.content.*;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowInsetsController;
import android.widget.TextView;
import androidx.core.graphics.ColorUtils;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.InteractionTest.*;

public class AppearanceTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private static final String[] MODES={"跟随系统","浅色","深色"};

    private void choose(ActivityScenario<MainActivity> scene,String label){
        await(scene,label);
        scene.onActivity(a->control(a,label).performClick());
    }
    private void expect(ActivityScenario<MainActivity> scene,String label,boolean night){
        long deadline=SystemClock.uptimeMillis()+12000;
        AtomicBoolean ready=new AtomicBoolean();
        do{
            SystemClock.sleep(100);
            scene.onActivity(a->{
                View name=find(a.getWindow().getDecorView(),label);
                if(name==null || !name.isSelected())return;
                int mode=a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
                if(mode!=(night?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO))return;
                int flags=a.getWindow().getInsetsController().getSystemBarsAppearance();
                assertEquals(!night,(flags&WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)!=0);
                assertEquals(!night,(flags&WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)!=0);
                TextView title=(TextView)find(a.u.currentPage,"深色模式");
                assertNotNull(title);
                int background=a.getColor(R.color.paper);
                assertEquals(night,ColorUtils.calculateLuminance(background)<.1);
                assertTrue("Profile title contrast",ColorUtils.calculateContrast(title.getCurrentTextColor(),background)>=4.5);
                ready.set(true);
            });
            if(ready.get())return;
        }while(SystemClock.uptimeMillis()<deadline);
        fail("Theme did not settle on "+label);
    }
    @Test public void lightAndDarkOverrideSystemAndSurviveRotation(){
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        int old=ctx.getSharedPreferences("preferences",0).getInt("appearance",0);
        Intent view=new Intent(ctx,MainActivity.class).setAction(Reminders.OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(view)){
            await(scene,"我的词书");choose(scene,"我的");await(scene,"深色模式");
            try{
                choose(scene,"深色");expect(scene,"深色",true);
                scene.recreate();expect(scene,"深色",true);
                choose(scene,"浅色");expect(scene,"浅色",false);
                choose(scene,"跟随系统");await(scene,"跟随系统");
            }finally{
                choose(scene,MODES[old]);
            }
        }
    }
}
