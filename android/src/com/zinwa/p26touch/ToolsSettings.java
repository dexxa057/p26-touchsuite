package com.zinwa.p26touch;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

final class ToolsSettings {
    private static TextView label(Context c,String value) {
        TextView text=new TextView(c);
        text.setText(value);
        text.setTextSize(15);
        text.setPadding(12,12,12,12);
        return text;
    }
    private static Button button(LinearLayout parent,int title,Runnable run){
        Button b=new Button(parent.getContext());
        b.setAllCaps(false);b.setText(title);b.setOnClickListener(v->run.run());
        parent.addView(b);return b;
    }
    private static void toggle(LinearLayout parent,int title,String key,boolean fallback) {
        Context c=parent.getContext();
        CheckBox b=new CheckBox(c);
        b.setText(title);b.setChecked(Prefs.option(c,key,fallback?1:0)!=0);
        b.setOnCheckedChangeListener((v,on)->{
            Prefs.optionSave(c,key,on?1:0);
            if(!on && key.equals("clips"))P26InputMethodService.eraseCopies();
        });
        parent.addView(b);
    }
    private static void range(LinearLayout parent,int title,String key,int from,int to,int initial,Runnable preview) {
        Context c=parent.getContext();
        TextView t=label(c,"");
        parent.addView(t);
        SeekBar seek=new SeekBar(c);
        int start=Prefs.option(c,key,initial);
        seek.setMax(to-from);
        seek.setProgress(start-from);
        t.setText(c.getString(title)+"  ·  "+start+" dp");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int n,boolean user) {
                if(!user)return;
                Prefs.optionSave(c,key,n+from);
                t.setText(c.getString(title)+"  ·  "+(n+from)+" dp");
                preview.run();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        parent.addView(seek);
    }

    static void show(Activity a) {
        ScrollView scroll=new ScrollView(a);
        LinearLayout items=new LinearLayout(a);
        int pad=Math.round(a.getResources().getDisplayMetrics().density*15);
        items.setPadding(pad,0,pad,pad);
        scroll.addView(items);
        items.setOrientation(LinearLayout.VERTICAL);
        items.addView(label(a,a.getString(R.string.discover380)));
        AlertDialog d=new AlertDialog.Builder(a).setTitle(R.string.tools380).setView(scroll)
                .setPositiveButton(android.R.string.ok,null).create();
        button(items,R.string.practice380,()->{d.dismiss();practice(a);});
        TextView preview=label(a,"←     P26 TouchSuite     →");
        preview.setGravity(Gravity.CENTER);
        items.addView(preview);
        Runnable paint=()->{
            preview.setBackgroundColor(Prefs.center(a));
            preview.setTextColor(0xFFFFFFFF);
            preview.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,Prefs.typeSize(a));
            preview.setHeight(Math.round(Prefs.row(a)*a.getResources().getDisplayMetrics().density));
        };
        paint.run();
        String[] palettes=a.getString(R.string.themes380).split(" · ");
        Button palette=button(items,R.string.palette380,()->{});
        Runnable theme=()->palette.setText(a.getString(R.string.palette380)+" · "+palettes[Prefs.theme(a)]);
        theme.run();
        palette.setOnClickListener(v->{Prefs.optionSave(a,"theme",(Prefs.theme(a)+1)%3);theme.run();paint.run();});
        range(items,R.string.size380,"typeSize",13,20,15,paint);
        range(items,R.string.height380,"row",44,62,48,paint);
        toggle(items,R.string.emoji380,"hints",true);
        toggle(items,R.string.cursor380,"cursorFast",false);
        toggle(items,R.string.history380,"clips",false);
        button(items,R.string.erase380,P26InputMethodService::eraseCopies);
        items.addView(label(a,"🎙  "+a.getString(R.string.voice380)));
        Button model=button(items,R.string.download380,()->{});
        OfflineVoice.configure(a,model);
        Button mic=button(items,R.string.mic380,()->a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},380));
        mic.setEnabled(!OfflineVoice.permitted(a));
        d.show();
    }

    private static void practice(Activity a) {
        String[] tasks=a.getString(R.string.tasks380).split(" · ");
        LinearLayout rows=new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        TextView progress=label(a,"1 / 4    "+tasks[0]);
        EditText edit=new EditText(a);
        edit.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        edit.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_DONE);
        edit.setSingleLine(true);
        edit.setSaveEnabled(false);
        rows.addView(progress);rows.addView(edit);
        edit.addTextChangedListener(new TextWatcher(){
            int step;
            boolean pending;
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(Editable s){
                if(step>=4 || pending || s.length()==0)return;
                String t=s.toString().trim();
                boolean ok=step==0?t.equals("A"):step==1?t.codePoints().anyMatch(x->x>=0x1f000 || x>=0x2600&&x<=0x27ff):
                        step==2?t.matches("[0-9]"):t.codePoints().filter(Character::isLetter).count()>=3;
                if(!ok)return;
                pending=true;
                progress.setText("✓  "+tasks[step]);
                edit.postDelayed(()->{
                    step++;edit.setText("");pending=false;
                    if(step<4)progress.setText((step+1)+" / 4    "+tasks[step]);
                    else {progress.setText(R.string.done380);edit.setEnabled(false);}
                },450);
            }
        });
        AlertDialog d=new AlertDialog.Builder(a).setTitle(R.string.practice380).setView(rows)
                .setPositiveButton(android.R.string.ok,null).create();
        d.show();edit.requestFocus();
        edit.post(()->a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(edit,0));
    }
}
