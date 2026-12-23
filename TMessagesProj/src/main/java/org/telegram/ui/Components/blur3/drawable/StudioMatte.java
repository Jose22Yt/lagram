package org.telegram.ui.Components.blur3.drawable;

import static org.telegram.ui.Components.blur3.drawable.Studio06.*;

/** Perimeter and lighting from Estudio 06, in texture pixels. The clip supplies edge coverage. */
final class StudioMatte {
    final int w,h;
    final int[] p;
    final boolean dark,circle;
    final double rx,ry,a,b,power,q;
    private static final double STEP=Math.PI/256;
    private final double[] arc=new double[129];
    private final float[] profile=new float[2050];
    private final boolean moveTop,moveBottom;

    StudioMatte(int w,int h,double rx,double ry,boolean dark,boolean circle,int[] p) {
        this.w=w; this.h=h; this.rx=rx; this.ry=ry;
        this.dark=dark; this.circle=circle; this.p=p;
        a=w*.5-rx; b=h*.5-ry;
        power=circle?2:2+(100-p[CURVE])*.024;
        moveTop=p[TOP]!=0||p[LENGTH]!=50;
        moveBottom=p[BOTTOM]!=0||p[LOW]!=50;
        if(!(moveTop||moveBottom)) { q=0;return; }
        for(int i=0;i<128;i++){
            double t=(i+.5)*STEP;
            arc[i+1]=arc[i]+STEP*Math.hypot(rx*Math.cos(t),ry*Math.sin(t));
        }
        q=a+arc[128]+b;
        for(int i=0,j=0;i<=1024;i++){
            double dist=i*q/1024;
            while(j<127&&a+arc[j+1]<dist)j++;
            double theta=dist<=a?0:Math.min(Math.PI/2,(j+(dist-a-arc[j])/(arc[j+1]-arc[j]))*STEP);
            double f=fade(dist<=a?w*.5-dist:rx*(1-Math.sin(theta)));
            double normal=Math.pow(Math.cos(theta),1.25);
            profile[i*2]=(float)(normal*f);
            profile[i*2+1]=(float)(normal*(.24+.76*f));
        }
    }
    private double fade(double x) {
        if(circle)return 1;
        double t=Math.min(1,x/Math.min(w*.5,1.325*h));
        return t*t*(3-2*t);
    }
    private double position(double x,double y) {
        double X=Math.abs(x),Y=Math.abs(y),s;
        if(X<=a)s=X;
        else if(Y<=b)s=q-Y;
        else {
            double t=Math.atan2((X-a)/rx,(Y-b)/ry)/STEP;
            int j=Math.min(127,(int)t);
            s=a+arc[j]+(t-j)*(arc[j+1]-arc[j]);
        }
        return (x<0?-1:1)*(y<0?s:2*q-s)/(4*q);
    }
    private double edge(double s,double center,int length,double narrow,double wide) {
        if(length==0)return 0;
        double z=Math.abs(s-center),t=Math.abs(z-Math.round(z))*200/length;
        if(t>=1)return 0;
        double pos=t*1024,f=pos-(int)pos;
        int k=(int)pos*2;
        return (profile[k]+(profile[k+2]-profile[k])*f)*narrow
                +(profile[k+1]+(profile[k+3]-profile[k+1])*f)*wide;
    }
    private static int channel(double d) { return (int)Math.max(0,Math.min(255,Math.rint(d))); }

    int pixel(int x,int y) {
        double px=x+.5-w*.5,py=y+.5-h*.5;
        double u=Math.max(0,Math.abs(py)-b)/ry,nx=Math.max(0,Math.abs(px)-a)/rx;
        double d=Math.max(0,1-(power==2?Math.sqrt(nx*nx+u*u):Math.pow(Math.pow(nx,power)+Math.pow(u,power),1/power)));
        double f=fade(w*.5-Math.abs(px)),n=69*Math.exp(-d/.031),wide=15*Math.exp(-d/.145);
        double sky=Math.pow(u,1.25)*(f*n+(.24+.76*f)*wide);
        if(moveTop||moveBottom) {
            double s=position(px,py);
            boolean upper=Math.abs(s)<=.25;
            double top=moveTop?edge(s,p[TOP]/360.,p[LENGTH],n,wide):(upper?sky:0);
            double bottom=moveBottom?edge(s,.5+p[BOTTOM]/360.,p[LOW],n,wide):(upper?0:sky);
            double hi=Math.max(top,bottom),lo=Math.min(top,bottom);
            sky=hi-lo*.06*Math.pow(lo/(hi+.00001),7);
        }
        double base=dark?68.4+6.9*u-7.2*Math.exp(-d/.18)*(1-u):237+5*u-10*(1-u)*Math.exp(-d/.13);
        double shine=Math.min(1,sky/(dark?55:57)),opacity=.72+.22*shine;
        double raw=dark?Math.round((base+sky-25*(1-opacity))/opacity):base+14*shine;
        double alpha=(dark?Math.round(opacity*255):191+60*shine)+(p[ALPHA]-(dark?72:75))*2.55;
        int noise=(x+y*w)*1597334677;
        noise=(noise^(noise>>>16))*0x85ebca77;
        double grain=((noise&0xffffffffL)/4294967296.-.5)*p[GRAIN]*.42;
        int zero=dark?68:237;
        double tone=raw+(raw-zero)*(p[CONTRAST]-100)/100+(p[TONE]-zero)+p[LUM]
                +(.5-y/(double)Math.max(1,h-1))*p[GRAD]*.45+grain+(base-zero)*(p[DEPTH]-100)/100;
        return channel(alpha)<<24|channel(tone)<<16|channel(tone+(dark?0:1))<<8|channel(tone+(dark?2:-1));
    }

    int[] render() {
        int[] pixels=new int[w*h];
        // Only the straight run with unshifted lights is constant across a row.
        int margin=(int)Math.ceil(Math.max(rx,1.325*h));
        boolean flat=!moveTop&&!moveBottom&&p[GRAIN]==0&&2*margin+1<w;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int color=pixel(x,y);
            pixels[y*w+x]=color;
            if(flat&&x==margin){
                java.util.Arrays.fill(pixels,y*w+x,(y+1)*w-margin,color);
                x=w-margin-1;
            }
        }
        return pixels;
    }
}
