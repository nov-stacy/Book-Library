package ru.homebooks.library;

import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import androidx.activity.ComponentActivity;
import java.util.*;

/** The five fixed publication types; subjects remain in BookTypesActivity. */
public final class BookKindsActivity extends ComponentActivity {
    private LibraryApp app;
    private final Map<BookKind,Button> buttons=new EnumMap<>(BookKind.class);
    private int request;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LibraryApp)getApplication();
        LinearLayout root=Ui.column(this);root.setBackgroundColor(Ui.PAPER);setContentView(root);Ui.insets(root);
        root.addView(Ui.toolbar(this,"Типы","menu",()->Navigation.show(this,false)));
        ScrollView scroll=new ScrollView(this);LinearLayout body=Ui.column(this);
        body.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        for(BookKind kind:BookKind.values()){
            Button button=Ui.outlinedAction(this,kind.plural+" · …",()->startActivity(new Intent(this,MainActivity.class).putExtra("bookKindId",kind.id)));
            button.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
            button.setMinHeight(Ui.dp(this,64));button.setMinimumHeight(Ui.dp(this,64));
            Ui.withIcon(this,button,kind.icon,Ui.GREEN);buttons.put(kind,button);
            body.addView(button,new LinearLayout.LayoutParams(-1,-2));Ui.gap(body,10);
        }
    }
    @Override protected void onResume(){
        super.onResume();int token=++request;
        app.io.execute(()->{try{
            Map<BookKind,Integer> counts=app.store.bookKindCounts();
            runOnUiThread(()->{if(isDestroyed()||token!=request)return;
                for(BookKind kind:BookKind.values()){
                    Button button=buttons.get(kind);int count=counts.get(kind);
                    button.setText(kind.plural+" · "+count);button.setContentDescription(kind.plural+". Записей: "+count+". Открыть список");
                }
            });
        }catch(Exception error){runOnUiThread(()->{if(!isDestroyed()&&token==request)Toast.makeText(this,"Не удалось загрузить типы",Toast.LENGTH_LONG).show();});}});
    }
    @Override protected void onDestroy(){request++;super.onDestroy();}
}
