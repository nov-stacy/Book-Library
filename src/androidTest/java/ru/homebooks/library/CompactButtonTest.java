package ru.homebooks.library;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.widget.Button;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompactButtonTest {
    @Test public void compactOutlineKeepsTouchTargetAndTextAtLargeFont(){
        Context base=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",base.getPackageName());
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            for(float scale:new float[]{1f,1.3f}){
                Configuration config=new Configuration(base.getResources().getConfiguration());config.fontScale=scale;
                Context context=base.createConfigurationContext(config);
                Button button=Ui.compactAction(context,"Выбрать",()->{});
                button.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(context,320),View.MeasureSpec.AT_MOST),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                button.layout(0,0,button.getMeasuredWidth(),button.getMeasuredHeight());
                Bitmap bitmap=Bitmap.createBitmap(button.getWidth(),button.getHeight(),Bitmap.Config.ARGB_8888);
                try{
                    button.draw(new Canvas(bitmap));assertTrue(button.getHeight()>=Ui.dp(context,48));
                    assertEquals(button.getHeight()-2*Ui.dp(context,8),((InsetDrawable)button.getBackground()).getDrawable().getBounds().height());
                    assertTrue(button.getLayout().getHeight()<=button.getHeight()-button.getCompoundPaddingTop()-button.getCompoundPaddingBottom());
                    if(scale==1f)assertEquals(Ui.dp(context,48),button.getHeight());
                }finally{bitmap.recycle();}
            }
        });
    }

    @Test public void filterRefreshKeepsTextAwayFromVisibleEdges(){
        Context base=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",base.getPackageName());
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            for(float scale:new float[]{1f,1.3f}){
                Configuration config=new Configuration(base.getResources().getConfiguration());config.fontScale=scale;Context context=base.createConfigurationContext(config);
                for(String caption:new String[]{"Все книги","Все тематики","Художественная литература"}){
                    Button button=Ui.button(context,caption,()->{});button.setTextSize(14);button.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
                    for(boolean active:new boolean[]{false,true,false}){
                        Ui.filterStyle(button,active);
                        button.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(context,140),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));button.layout(0,0,button.getMeasuredWidth(),button.getMeasuredHeight());
                        Bitmap frame=Bitmap.createBitmap(button.getWidth(),button.getHeight(),Bitmap.Config.ARGB_8888);
                        try{
                            button.draw(new Canvas(frame));android.graphics.Rect fill=((InsetDrawable)button.getBackground()).getDrawable().getBounds();
                            assertTrue("Label has room after a background refresh",button.getPaddingLeft()-fill.left>=Ui.dp(context,12));
                            assertTrue("Chevron has room at the right edge",button.getWidth()-fill.right+button.getPaddingRight()>=Ui.dp(context,12));
                            assertTrue("Text is inset from the visible fill at the top",button.getCompoundPaddingTop()-fill.top>=Ui.dp(context,6)-1);
                            assertTrue("Text is inset from the visible fill at the bottom",button.getHeight()-fill.bottom+button.getCompoundPaddingBottom()>=Ui.dp(context,6)-1);
                            assertTrue("A long caption fits without clipping",button.getLayout().getHeight()<=button.getHeight()-button.getCompoundPaddingTop()-button.getCompoundPaddingBottom());
                            if(scale==1f&&caption.startsWith("Все"))assertEquals("Normal filters retain their 32 dp visible height",Ui.dp(context,32),fill.height());
                        }finally{frame.recycle();}
                    }
                }
            }
        });
    }
}
