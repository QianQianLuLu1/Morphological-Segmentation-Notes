package com.chaiciji.app;

import android.view.View;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.InteractionTest.*;

public class RootFamilyFlowTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private void click(ActivityScenario<MainActivity> scene,String label){
        await(scene,label);
        scene.onActivity(a->{
            View target=find(a.u.currentPage,label);
            if(target==null)target=control(a,label);
            while(!target.isClickable() && target.getParent() instanceof View)target=(View)target.getParent();
            assertTrue(label,target.performClick());
        });
    }
    private void back(ActivityScenario<MainActivity> scene){
        scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
    }
    @Test public void pendingPracticeRestoresItsWordAndReturnsThroughFamiliesToMedals(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"我的");click(scene,"成就中心");click(scene,"词根家族");
            String[] selected=new String[2];
            scene.onActivity(a->{
                Album book=a.collection();
                RootFamilies.Group g=RootFamilies.groups(book.cards,book.rewards,"词根","",true)
                        .stream().filter(group->!group.lit()).findFirst().get();
                selected[0]=g.part;selected[1]=g.pending().get(0).word;
                ((EditText)findDescription(a.u.currentPage,"搜索构词")).setText(" "+g.part);
            });
            // Recreate during filtering to avoid reading a stale row from the preceding query.
            scene.recreate();click(scene,selected[0]);click(scene,"专练未升金词");
            click(scene,"查看答案");scene.recreate();await(scene,"拆词记忆");await(scene,selected[1]);
            back(scene);await(scene,"专题学习");back(scene);
            scene.onActivity(a->assertEquals(" "+selected[0],
                    ((EditText)findDescription(a.u.currentPage,"搜索构词")).getText().toString()));
            back(scene);await(scene,"金卡收藏家");back(scene);click(scene,"学习");
            click(scene,"专项练习");click(scene,"词根词缀专题");scene.recreate();await(scene,"前缀");
            back(scene);await(scene,"今日任务");
        }
    }
}
