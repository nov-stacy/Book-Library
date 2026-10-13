package ru.homebooks.library;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

/** Retains one save/delete across activity recreation; requests contain captured values only. */
public final class EditorOperation extends AndroidViewModel {
    interface Write { long run(LibraryStore store); }
    static final class State {
        final boolean busy;
        final Long id;
        final Exception error;
        State(boolean busy,Long id,Exception error){this.busy=busy;this.id=id;this.error=error;}
    }
    final MutableLiveData<State> state=new MutableLiveData<>(new State(false,null,null));
    private final Handler main=new Handler(Looper.getMainLooper());
    public EditorOperation(Application application){super(application);}
    boolean busy(){return state.getValue().busy;}
    void start(Write write){
        if(busy()||state.getValue().id!=null)return;
        state.setValue(new State(true,null,null));
        LibraryApp app=getApplication();
        app.io.execute(()->{
            State result;
            try{result=new State(false,write.run(app.store),null);}
            catch(Exception e){android.util.Log.e("EditorOperation","Write failed",e);result=new State(false,null,e);}
            State ready=result;main.post(()->state.setValue(ready));
        });
    }
    static void enable(View view,boolean enabled){
        view.setEnabled(enabled);
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)enable(group.getChildAt(i),enabled);}
    }
}
