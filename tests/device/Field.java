package local.p26.validation;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.view.inputmethod.*;
import android.text.*;

public class Field extends Activity {
    // A blank, non-private field is needed only to verify the tools popup.
    // The test never types a word, opens the microphone or reads clipboard contents.
    boolean toolsField;
    EditText box;
    TextView title;
    InputMethodManager imm;
    volatile int pre, direct, commits, edits, connections;
    public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(64,160,64,16);
        title=new TextView(this);
        title.setTextSize(20);
        title.setText("P26 • Test du clavier");
        l.addView(title);
        box=new EditText(this) {
            public InputConnection onCreateInputConnection(EditorInfo info) {
                InputConnection base=super.onCreateInputConnection(info);
                info.imeOptions |= EditorInfo.IME_FLAG_NO_EXTRACT_UI;
                if (toolsField) info.imeOptions &= ~EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
                else info.imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
                connections++;
                return base==null?null:new InputConnectionWrapper(base,false) {
                    public boolean commitText(CharSequence text,int p) {
                        commits++;
                        return super.commitText(text,p);
                    }
                    public boolean commitText(CharSequence text,int p,TextAttribute attr) {
                        commits++;
                        return super.commitText(text,p,attr);
                    }
                    public boolean deleteSurroundingText(int a,int b) {
                        edits++;
                        return super.deleteSurroundingText(a,b);
                    }
                };
            }
            public boolean onKeyPreIme(int code, KeyEvent ev) {
                if(ev.getAction()==0)pre++;
                return super.onKeyPreIme(code,ev);
            }
            public boolean onKeyDown(int code,KeyEvent ev) {
                direct++;
                return super.onKeyDown(code,ev);
            }
        };
        box.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        box.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        box.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        box.setTextSize(21);
        box.setMinLines(2);
        l.addView(box);
        setContentView(l);
        imm=getSystemService(InputMethodManager.class);
        box.requestFocus();
        box.postDelayed(()->imm.showSoftInput(box,InputMethodManager.SHOW_IMPLICIT),200);
    }
}
