package com.chaiciji.app;

import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;
import static com.chaiciji.app.Ui.*;

/** A window owns its palette. An outgoing window can finish drawing in its
 * original colours while Android recreates the activity for the new mode. */
final class Appearance {
    static final String[] OPTIONS={"跟随系统","浅色","深色"};
    private static final int[] MODES={UiModeManager.MODE_NIGHT_AUTO,
            UiModeManager.MODE_NIGHT_NO,UiModeManager.MODE_NIGHT_YES};
    private static final String KEY="appearance";
    final boolean night;
    final int paper;
    Appearance(Context context){
        night=isDark(context);
        paper=context.getColor(R.color.paper);
    }
    static boolean isDark(Context context){
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                ==Configuration.UI_MODE_NIGHT_YES;
    }
    static int choice(MainActivity a){
        int selected=a.prefs.getInt(KEY,0);
        return selected<0 || selected>=OPTIONS.length?0:selected;
    }
    static void select(MainActivity a,int index){
        if(choice(a)==index)return;
        a.prefs.edit().putInt(KEY,index).apply();
        // API 31+ applies this before the splash screen and recreates windows
        // on an effective change. AUTO removes the per-app override.
        a.getSystemService(UiModeManager.class).setApplicationNightMode(MODES[index]);
    }

    // A colour can mean different things when used as text or as a surface.
    int foreground(int color){
        if(!night)return color;
        if(color==INK)return 0xffeaf5f0;
        if(color==SUB || color==0xff50675f)return 0xffb1c6bf;
        if(color==TEAL)return 0xff8ee7cc;
        if(color==DARK[0])return 0xffc1d6ce;
        if(color==DARK[1])return 0xffa7d8ff;
        if(color==DARK[2])return 0xffd8c6ff;
        if(color==DARK[3])return 0xffffd785;
        if(color==0xff943909 || color==0xffa4381f)return 0xffffb79e;
        if(color==0xff96a29d || color==0xff89928d || color==0xff808c88)return 0xff9fb4ad;
        return color;
    }
    int surface(int color){
        if(!night)return color;
        if(color==PAPER)return paper;
        if(color==WHITE)return 0xff1b302d;
        if(color==INK)return 0xff143d35;
        if(color==LINE)return 0xff37514b;
        if(color==WASH || color==0xffdeece5)return 0xff112320;
        if(color==MINT)return 0xff205448;
        if(color==AQUA)return 0xff1d473e;
        if(color==TEAL)return 0xff12755f;
        if(color==SUN)return 0xff604820;
        if(color==BLUSH || color==PEACH)return 0xff56372f;
        if(color==LILAC || color==SOFT[2])return 0xff3c3355;
        if(color==BLUE || color==SOFT[1])return 0xff1f3b52;
        if(color==SOFT[0])return 0xff2b403c;
        if(color==SOFT[3])return 0xff493b20;
        return color;
    }
    int outline(int color){
        if(!night)return color;
        if(color==INK)return 0xff4c7165;
        if(color==LINE)return surface(LINE);
        return foreground(color);
    }
    int action(int color){
        if(!night)return color;
        if(color==MINT)return 0xff83e3c2;
        if(color==SUN)return 0xffffd174;
        if(color==INK)return 0xff206954;
        return color;
    }
    int actionText(int fill,int color){
        return night && (fill==MINT || fill==SUN)?0xff0d3028:foreground(color);
    }
}
