package com.chaiciji.app;

import android.view.View;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import java.util.Arrays;
import org.junit.*;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class GoalSuggestionFlowTest {
    @Rule public final TestHome home=new TestHome(0);

    @Test public void fillOnlyEditsTheDraftAndAnExamLeavesTheEstimateReadOnly(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                Store.State state=new Store.State(new Store.Catalog(Arrays.asList(a.state.cards),"demo"),
                        new int[a.state.copies.length],a.state.books);
                state.learning.remaining=100;
                state.learning.fresh=1;
                a.state=state;
                a.screens.studyPages.goals(null);
            });
            await(scene,"保存目标");
            scene.onActivity(a->{
                View page=a.u.currentPage;
                EditText minutes=(EditText)findDescription(page,"今日可用分钟数");
                EditText target=(EditText)findDescription(page,"每日新词目标");
                assertNotNull(minutes);assertNotNull(target);
                minutes.setText("0");
                assertNull(find(page,"填入建议目标"));
                minutes.setText("1");
                assertEquals("10",target.getText().toString());
                long now=System.currentTimeMillis();
                if(Learning.tomorrow(now)-now>=60_000 && Learning.day(now)==a.state.learning.date){
                    control(a,"填入建议目标").performClick();
                    assertEquals("3",target.getText().toString());
                }
                assertEquals(10,a.state.learning.target);
                a.state.learning.plan=new ExamPlan(0,a.state.learning.date+30,5);
                a.screens.studyPages.refreshGoals();
                assertNull(find(page,"填入建议目标"));
                assertEquals(10,a.state.learning.target);
            });
        }
    }
}
