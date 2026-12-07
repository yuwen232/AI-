package com.shengyidazi.crm.ui;

import android.app.*;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.*;
import android.widget.*;

public final class NativeUi {
    public static final int PAPER=Color.rgb(248,242,232),CARD=Color.rgb(255,250,242),OLIVE=Color.rgb(79,86,65),
            INK=Color.rgb(39,41,31),MUTED=Color.rgb(93,94,80),LINE=Color.rgb(217,208,195),WARM=Color.rgb(156,90,63);
    public static int dp(Context c,int n) { return Math.round(c.getResources().getDisplayMetrics().density*n); }
    public static LinearLayout column(Context c) { LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);return v; }
    public static LinearLayout row(Context c) { LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v; }
    public static GradientDrawable shape(Context c,int color,int radius,boolean border) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));
        if(border)d.setStroke(dp(c,1),LINE);return d;
    }
    public static TextView text(Context c,String value,int size,int color) {
        TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        t.setLineSpacing(dp(c,3),1f);return t;
    }
    public static TextView title(Context c,String value) {
        TextView t=text(c,value,28,INK);t.setTypeface(Typeface.create("serif",Typeface.NORMAL));return t;
    }
    public static void gap(LinearLayout p,int size) { Space s=new Space(p.getContext());p.addView(s,new LinearLayout.LayoutParams(1,dp(p.getContext(),size))); }
    public static Button button(Context c,String label,boolean primary,Runnable click) {
        Button b=new Button(c);b.setText(label);b.setTextSize(15);b.setAllCaps(false);b.setMinHeight(dp(c,48));
        b.setTextColor(primary?CARD:OLIVE);b.setBackground(shape(c,primary?OLIVE:CARD,14,!primary));
        b.setPadding(dp(c,14),dp(c,10),dp(c,14),dp(c,10));b.setContentDescription(label);
        b.setOnClickListener(v->click.run());return b;
    }
    public static void addButton(LinearLayout p,String label,boolean primary,Runnable click) {
        gap(p,10);p.addView(button(p.getContext(),label,primary,click),new LinearLayout.LayoutParams(-1,-2));
    }
    public static LinearLayout card(LinearLayout p) {
        Context c=p.getContext();LinearLayout v=column(c);v.setPadding(dp(c,18),dp(c,18),dp(c,18),dp(c,18));
        v.setBackground(shape(c,CARD,20,true));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(c,12);
        p.addView(v,lp);return v;
    }
    public static EditText field(LinearLayout p,String label,String value,boolean multi) {
        Context c=p.getContext();gap(p,14);p.addView(text(c,label,13,MUTED));
        EditText e=new EditText(c);e.setText(value);e.setTextColor(INK);e.setTextSize(16);e.setContentDescription(label);
        e.setPadding(dp(c,12),dp(c,10),dp(c,12),dp(c,10));e.setBackground(shape(c,CARD,12,true));
        e.setMinHeight(dp(c,multi?110:48));e.setGravity(Gravity.TOP|Gravity.START);
        e.setInputType(InputType.TYPE_CLASS_TEXT|(multi?InputType.TYPE_TEXT_FLAG_MULTI_LINE:InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));
        if(!multi) e.setSingleLine(true);
        else e.setMaxHeight(dp(c,260));
        p.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;
    }
    public static Spinner select(LinearLayout p,String label,String[] values,int selected) {
        gap(p,14);p.addView(text(p.getContext(),label,13,MUTED));Spinner s=new Spinner(p.getContext());
        ArrayAdapter<String> adapter=new ArrayAdapter<>(p.getContext(),android.R.layout.simple_spinner_dropdown_item,values);
        s.setAdapter(adapter);s.setSelection(selected);s.setContentDescription(label);s.setMinimumHeight(dp(p.getContext(),48));
        p.addView(s,new LinearLayout.LayoutParams(-1,-2));return s;
    }
    public static CheckBox check(LinearLayout p,String label,boolean checked) {
        CheckBox c=new CheckBox(p.getContext());c.setText(label);c.setTextColor(INK);c.setChecked(checked);
        c.setMinHeight(dp(p.getContext(),48));c.setContentDescription(label);gap(p,8);p.addView(c);return c;
    }
    public static EditText date(LinearLayout p,String value) {
        EditText e=field(p,"下次跟进日期",value,false);e.setFocusable(false);e.setHint("选择日期");
        e.setOnClickListener(v->{
            java.time.LocalDate d;
            try {d=java.time.LocalDate.parse(e.getText().toString());}catch(Exception ignored){d=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));}
            new DatePickerDialog(p.getContext(),(picker,y,m,day)->e.setText(java.time.LocalDate.of(y,m+1,day).toString()),d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();
        });return e;
    }
    public static AlertDialog dialog(Activity a,String title,LinearLayout form) {
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.addView(form);
        form.setPadding(dp(a,20),dp(a,8),dp(a,20),dp(a,24));
        AlertDialog d=new AlertDialog.Builder(a).setTitle(title).setView(scroll).setNegativeButton("返回",null).create();
        d.setOnShowListener(v->{ if(d.getWindow()!=null){d.getWindow().setBackgroundDrawable(shape(a,PAPER,24,false));d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}});
        d.show();return d;
    }
    public static void message(Context c,String text) { Toast.makeText(c,text,Toast.LENGTH_LONG).show(); }
    public static void error(TextView label,String value) { label.setText(value);label.setTextColor(WARM);label.setVisibility(View.VISIBLE); }
}
