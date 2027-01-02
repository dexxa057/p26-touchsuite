package com.zinwa.p26touch;

/** Time is accumulated before spatial thinning. Always reserve a final sample. */
public final class GestureTrace {
    public final float[] x=new float[512],y=new float[512];
    final int[] time=new int[512],pause=new int[512];
    // Anchor indexes are monotone. Collect possible dwells while the finger
    // moves so preview and release need not rescan all 512 positions.
    final int[] stops=new int[512];
    int stopCount;
    private int clock,anchor;
    public int count;

    void copyFrom(GestureTrace other) {
        stopCount=other.stopCount;
        System.arraycopy(other.stops,0,stops,0,stopCount);
        count=other.count;
        clock=other.clock;
        anchor=other.anchor;
        System.arraycopy(other.x,0,x,0,count);
        System.arraycopy(other.y,0,y,0,count);
        System.arraycopy(other.time,0,time,0,count);
        System.arraycopy(other.pause,0,pause,0,count);
    }
    public void start(float px,float py) {
        clock=anchor=count=stopCount=0;
        append(px,py);
    }
    private void append(float px,float py) {
        x[count]=px;
        y[count]=py;
        time[count]=clock;
        pause[count++]=0;
    }
    public void move(float px,float py,int dt) {
        if(count==0 || count>=x.length-1)return;
        clock+=Math.max(0,Math.min(dt,250));
        float dx=px-x[anchor],dy=py-y[anchor];
        boolean still=dx*dx+dy*dy<=.00065f;
        if(still){
            int duration=clock-time[anchor];
            if(pause[anchor]<10 && duration>=10)stops[stopCount++]=anchor;
            pause[anchor]=duration;
        }
        dx=px-x[count-1];dy=py-y[count-1];
        if(dx*dx+dy*dy<.008f*.008f)return;
        if(!still)anchor=count;
        append(px,py);
    }
    public void finish(float px,float py) {
        if(count>0 && count<x.length)append(px,py);
    }
}
