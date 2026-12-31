package com.chaiciji.app;

import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** The one-word dialog and the five-word round use identical tile controls. */
final class DrillTiles {
    private DrillTiles(){}
    static void add(Ui u,LinearLayout body,Drill.Puzzle task,int[] selection,Consumer<String> submit){
        if(selection!=null)for(int pos:selection)task.take(pos);
        TextView line=u.fit("",12,26,TEAL,true);
        line.setBackground(u.shape(AQUA,16));u.pad(line,10,2);
        line.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(body,line,MATCH,59);u.gap(body,12);
        LinearLayout grid=u.col(),edit=u.row();
        List<TextView> buttons=new ArrayList<>();
        TextView check=u.button("提交答案",INK,WHITE,()->{
            if(task.full())submit.accept(task.spelling());
        });
        TextView undo=u.button("撤销",WASH,INK,()->{}),reset=u.button("重置",WASH,INK,()->{});
        Runnable update=()->{
            String text=task.spelling();
            Motion.text(u,line,text.isEmpty()?"点选下方词块":text);
            for(int i=0;i<buttons.size();i++){
                TextView button=buttons.get(i);
                boolean taken=task.used(i);
                button.setSelected(taken);
                button.setStateDescription(taken?"已选":"未选");
                Motion.enabled(u,button,!taken && !task.full(),taken?.32f:.72f);
            }
            Motion.enabled(u,check,task.full(),.48f);
            Motion.enabled(u,undo,!text.isEmpty(),.48f);
            Motion.enabled(u,reset,!text.isEmpty(),.48f);
        };
        LinearLayout row=null;
        for(int i=0;i<task.tiles.size();i++){
            int pos=i;
            if(i%2==0){
                if(i>0)u.gap(grid,8);
                row=u.row();u.add(grid,row,MATCH,WRAP);
            }else u.gap(row,9);
            TextView tile=u.button(task.tiles.get(i),WHITE,INK,()->{
                if(task.take(pos)){update.run();u.haptics.fire(Cue.SELECT);}
            });
            buttons.add(tile);u.add(row,tile,0,50,1);
        }
        u.add(body,grid,MATCH,WRAP);u.gap(body,10);
        u.click(undo,()->{task.undo();update.run();});
        u.click(reset,()->{task.reset();update.run();});
        u.add(edit,undo,0,46,1);u.gap(edit,8);u.add(edit,reset,0,46,1);
        u.add(body,edit,MATCH,WRAP);u.gap(body,13);
        u.add(body,check,MATCH,51);
        update.run();
    }
}
