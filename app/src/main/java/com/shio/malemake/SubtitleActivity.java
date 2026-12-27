package com.shio.malemake;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

import static android.view.ViewGroup.LayoutParams.*;

/** Magnify a region of the decoded local frame without changing the saved movie. */
public final class SubtitleActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final SubtitleArea area=new SubtitleArea();
    private VideoView video;
    private ImageView enlarged;
    private TextView hint,play,scale,clock;
    private LinearLayout header;
    private View marker;
    private SeekBar seek;
    private boolean prepared,copying,dragging,active,resume=true;
    private int position,misses;
    private Bitmap writing,displayed;
    private static final int INK=0xff082737, TEAL=0xff15485d, WHITE=0xfff4ffff;

    private int dp(float size) { return Math.round(size*getResources().getDisplayMetrics().density); }

    private LinearLayout strip() {
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        return row;
    }
    private TextView label(String value,float size) {
        TextView text=new TextView(this);
        text.setText(value);
        text.setTextColor(WHITE);
        text.setTextSize(size);
        text.setGravity(Gravity.CENTER);
        return text;
    }
    private Button control(String name,String description,View.OnClickListener press) {
        Button b=new Button(this);
        b.setText(name);
        b.setContentDescription(description);
        b.setTextColor(WHITE);
        b.setPadding(dp(3),0,dp(3),0);
        b.setTextSize(15);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(TEAL);
        bg.setCornerRadius(dp(14));
        b.setBackground(bg);
        b.setOnClickListener(press);
        return b;
    }
    private void add(LinearLayout line,View v,int width,int height,float weight) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width,height,weight);
        p.setMargins(dp(2),dp(2),dp(2),dp(2));
        line.addView(v,p);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Uri uri=getIntent().getData();
        if (uri==null || !"content".equals(uri.getScheme())) { finish(); return; }
        if (state!=null) {
            area.set(state.getFloat("x"),state.getFloat("y"));
            area.zoom=state.getInt("zoom",3);
            position=state.getInt("time");
            resume=state.getBoolean("playing",true);
        }
        LinearLayout root=strip();
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(INK);
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft()+dp(6),i.getSystemWindowInsetTop()+dp(4),
                    i.getSystemWindowInsetRight()+dp(6),i.getSystemWindowInsetBottom()+dp(4));
            return i.consumeSystemWindowInsets();
        });
        header=strip();
        add(header,control(Lang.text(SubtitleActivity.this,R.string.back),Lang.text(SubtitleActivity.this,R.string.back_files),v->finish()),dp(75),dp(44),0);
        add(header,label(Lang.text(SubtitleActivity.this,R.string.zoom_title),18),0,WRAP_CONTENT,1);
        add(header,control(Lang.text(SubtitleActivity.this,R.string.reset),Lang.text(SubtitleActivity.this,R.string.reset_zoom),v->{
            area.set(.1875f,.365f); area.zoom=3; mark();
        }),dp(75),dp(44),0);
        add(root,header,MATCH_PARENT,WRAP_CONTENT,0);

        FrameLayout stage=new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        video=new VideoView(this) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                if (prepared && (event.getAction()==MotionEvent.ACTION_DOWN || event.getAction()==MotionEvent.ACTION_MOVE)) {
                    area.set(event.getX()/getWidth(),event.getY()/getHeight());
                    mark();
                }
                if (event.getAction()==MotionEvent.ACTION_UP) performClick();
                return true;
            }
            @Override public boolean performClick() {
                super.performClick();
                mark();
                return true;
            }
        };
        stage.addView(video,new FrameLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT,Gravity.CENTER));
        marker=new View(this);
        GradientDrawable border=new GradientDrawable();
        border.setStroke(dp(2),0xffffbe58);
        border.setCornerRadius(dp(4));
        marker.setBackground(border);
        marker.setVisibility(View.INVISIBLE);
        stage.addView(marker,new FrameLayout.LayoutParams(1,1));
        video.setContentDescription(Lang.text(SubtitleActivity.this,R.string.zoom_position));
        video.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->mark());
        add(root,stage,MATCH_PARENT,0,1);
        enlarged=new ImageView(this);
        enlarged.setBackgroundColor(Color.BLACK);
        enlarged.setScaleType(ImageView.ScaleType.FIT_CENTER);
        enlarged.setContentDescription(Lang.text(SubtitleActivity.this,R.string.zoom_preparing));
        add(root,enlarged,MATCH_PARENT,dp(100),0);
        hint=label(Lang.text(SubtitleActivity.this,R.string.zoom_help),14);
        hint.setTextColor(0xffadf5ef);
        add(root,hint,MATCH_PARENT,dp(30),0);

        LinearLayout timeline=strip();
        seek=new SeekBar(this);
        seek.setContentDescription(Lang.text(SubtitleActivity.this,R.string.seek));
        clock=label("0:00",12);
        add(timeline,seek,0,dp(36),1);
        add(timeline,clock,WRAP_CONTENT,WRAP_CONTENT,0);
        add(root,timeline,MATCH_PARENT,WRAP_CONTENT,0);
        LinearLayout row=strip();
        play=control(Lang.text(SubtitleActivity.this,R.string.play),Lang.text(SubtitleActivity.this,R.string.play),v->{
            if (!prepared) return;
            if (video.isPlaying()) video.pause();
            else { if (video.getCurrentPosition()>=video.getDuration()-150) video.seekTo(0); video.start(); }
            sync();
        });
        play.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffd94431));
        add(row,control("−10",Lang.text(SubtitleActivity.this,R.string.rewind),v->skip(-10000)),0,dp(46),1);
        add(row,play,0,dp(46),1.45f);
        add(row,control("+10",Lang.text(SubtitleActivity.this,R.string.forward),v->skip(10000)),0,dp(46),1);
        add(row,control("−",Lang.text(SubtitleActivity.this,R.string.zoom_out),v->{ area.zoom=Math.max(2,area.zoom-1); mark(); }),0,dp(46),1);
        scale=label(area.zoom+"×",15);
        add(row,scale,dp(30),WRAP_CONTENT,0);
        add(row,control("+",Lang.text(SubtitleActivity.this,R.string.zoom_in),v->{ area.zoom=Math.min(5,area.zoom+1); mark(); }),0,dp(46),1);
        add(root,row,MATCH_PARENT,WRAP_CONTENT,0);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) { dragging=true; }
            @Override public void onProgressChanged(SeekBar s,int p,boolean user) {
                if(user && prepared) {
                    clock.setText(stamp(p));
                    if (!dragging) video.seekTo(p);
                }
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging=false;
                if (prepared) video.seekTo(s.getProgress());
            }
        });
        setContentView(root);
        resize();
        video.setOnPreparedListener(mp->{
            prepared=true;
            seek.setMax(Math.max(1,video.getDuration()));
            if(position>0 || !resume) video.seekTo(position);
            if(active && resume) video.start();
            mark();
        });
        video.setOnErrorListener((mp,what,extra)->{
            prepared=false;
            hint.setText(Lang.text(SubtitleActivity.this,R.string.player_error));
            hint.setVisibility(View.VISIBLE);
            return true;
        });
    }

    @Override protected void onStart() {
        super.onStart();
        if (video!=null) video.setVideoURI(getIntent().getData());
    }

    private void resize() {
        boolean compact=getResources().getConfiguration().screenHeightDp<470;
        header.setVisibility(compact?View.GONE:View.VISIBLE);
        hint.setVisibility(compact?View.GONE:View.VISIBLE);
        int height=getResources().getConfiguration().screenHeightDp;
        enlarged.getLayoutParams().height=dp(Math.max(54,Math.min(164,height*.19f)));
        enlarged.requestLayout();
    }
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        resize();
    }

    private final Runnable fade=()->marker.setVisibility(View.INVISIBLE);
    private void mark() {
        scale.setText(String.format(Locale.ROOT,"%d×",area.zoom));
        if(video.getWidth()==0 || video.getHeight()==0) return;
        int[] box=area.bounds(video.getWidth(),video.getHeight());
        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(box[2]-box[0],box[3]-box[1]);
        params.leftMargin=video.getLeft()+box[0];
        params.topMargin=video.getTop()+box[1];
        marker.setLayoutParams(params);
        marker.setVisibility(View.VISIBLE);
        ui.removeCallbacks(fade);
        ui.postDelayed(fade,1500);
    }
    private void skip(int ms) {
        if (prepared) video.seekTo(Math.max(0,Math.min(video.getDuration(),video.getCurrentPosition()+ms)));
    }
    private static String stamp(int ms) {
        return String.format(Locale.ROOT,"%d:%02d",Math.max(0,ms)/60000,Math.max(0,ms)/1000%60);
    }
    private void sync() {
        if (!prepared) return;
        boolean playing=video.isPlaying();
        video.setKeepScreenOn(playing);
        String action=playing?Lang.text(SubtitleActivity.this,R.string.pause):Lang.text(SubtitleActivity.this,R.string.play);
        if (!action.contentEquals(play.getText())) {
            play.setText(action); play.setContentDescription(action);
        }
        if (!dragging) {
            seek.setProgress(video.getCurrentPosition());
            String time=String.format(Locale.ROOT,"%s / %s",stamp(seek.getProgress()),stamp(video.getDuration()));
            if (!time.contentEquals(clock.getText())) clock.setText(time);
        }
    }
    private void copyRegion() {
        if (copying || !video.getHolder().getSurface().isValid()) return;
        Rect frame=video.getHolder().getSurfaceFrame();
        if(frame.isEmpty()) return;
        int[] box=area.bounds(frame.width(),frame.height());
        Rect src=new Rect(box[0],box[1],box[2],box[3]);
        int w=Math.min(1440,src.width()), h=Math.max(1,Math.round(w*src.height()/(float)src.width()));
        if (writing==null || writing.getWidth()!=w || writing.getHeight()!=h)
            writing=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        copying=true;
        try {
            PixelCopy.request(video,src,writing,result->{
                copying=false;
                if (!active) return;
                if (result==PixelCopy.SUCCESS) {
                    Bitmap previous=displayed;
                    displayed=writing;
                    writing=previous;
                    enlarged.setImageBitmap(displayed);
                    if (misses>10) hint.setText(Lang.text(SubtitleActivity.this,R.string.zoom_help));
                    misses=0;
                    if (previous==null) enlarged.setContentDescription(Lang.text(SubtitleActivity.this,R.string.zoom_ready));
                } else if (++misses==11) {
                    hint.setVisibility(View.VISIBLE);
                    hint.setText(Lang.text(SubtitleActivity.this,R.string.zoom_unavailable));
                }
            },ui);
        } catch (IllegalArgumentException unavailable) { copying=false; }
    }
    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if (!active) return;
            if (prepared) { sync(); copyRegion(); }
            ui.postDelayed(this,prepared && video.isPlaying()?120:280);
        }
    };
    @Override protected void onResume() {
        super.onResume();
        active=true;
        if (prepared && resume) video.start();
        ui.post(tick);
    }
    @Override protected void onPause() {
        active=false;
        ui.removeCallbacks(tick);
        if(prepared) {
            resume=video.isPlaying();
            position=video.getCurrentPosition();
            video.pause();
        }
        super.onPause();
    }
    @Override protected void onStop() {
        prepared=false;
        if(video!=null) video.stopPlayback();
        super.onStop();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putFloat("x",area.x); state.putFloat("y",area.y); state.putInt("zoom",area.zoom);
        state.putInt("time",position); state.putBoolean("playing",resume);
    }
    @Override protected void onDestroy() {
        active=false;
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
