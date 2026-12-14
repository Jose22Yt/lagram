package org.telegram.ui.Components.blur3.drawable;

/** Lagram Glass Lab v40. Straight-alpha ARGB, one design unit = 1/3 dp. */
public final class GlassLabPixels {
    public static final int CONTROL=1, FIELD=2, CARD=3;
    private GlassLabPixels() {}
    private static double clamp(double v) { return Math.max(0,Math.min(1,v)); }
    private static double sq(double v) { return v*v; }
    private static int byteValue(double v) { return (int)Math.rint(255*clamp(v)); }
    public static int padding(double scale) { return (int)Math.ceil(5*scale); }

    /** Width, height and radius are physical pixels. The returned buffer includes padding on each side. */
    public static int[] render(int width,int height,double radius,double scale,int kind,boolean dark,boolean live) {
        if (width<1 || height<1 || !(scale>0) || radius<=0 || width>8192 || height>8192 ||
                scale>8 || (long)width*height>4000000L) throw new IllegalArgumentException("Invalid glass bounds");
        int pad=padding(scale), stride=width+2*pad, rows=height+2*pad;
        int[] argb=new int[rows*stride];
        double w=width/scale,h=height/scale,r=Math.min(radius/scale,Math.min(w,h)*.5);
        boolean disk=width==height, field=kind==FIELD, card=kind==CARD;
        double top=card?.53:field?.51:disk?.59:.57, bottom=card?.48:field?.59:disk?.50:.48;
        double exponent=card?2.46:w>h?2.14:2, sigma=Math.sqrt((dark?1.48:1.92)+1/(scale*scale*6));
        double wash=card?.425:.4;
        int flat=live?0:dark?0xd1272727:(byteValue(wash)<<24)|0xffffff;
        for (int j=0;j<rows;j++) {
            double y=(j-pad+.5)/scale, dy=Math.max(0,Math.abs(y-h*.5)-h*.5+r);
            boolean reuse=false;
            double base=0,gain=0,transmission=0,ink=0;
            for(int i=0;i<stride;i++) {
                int index=j*stride+i;
                double x=(i-pad+.5)/scale,dx=Math.max(0,Math.abs(x-w*.5)-w*.5+r);
                boolean cached = dx==0 && reuse;
                if(!cached) {
                    double len=dx>0&&dy>0?Math.pow(Math.pow(dx,exponent)+Math.pow(dy,exponent),1/exponent):dx+dy;
                    double d=r-len;
                    if(d < -5)continue;
                    if(d>48){argb[index]=flat;continue;}
                    double nx=dx==0?0:Math.signum(x-w*.5)*Math.pow(dx/len,exponent-1);
                    double ny=dy==0?0:Math.signum(y-h*.5)*Math.pow(dy/len,exponent-1);
                    double norm=Math.hypot(nx,ny);
                    if(norm==0)norm=1;
                    double side=sq(nx/norm),up=.5-.5*ny/norm;
                    double depth=Math.max(0,d)/norm,edge=Math.exp(-depth/11);
                    double t=clamp(.5+d*scale/norm),coverage=t*t*(3-2*t);
                    double outer=(dark?.07+.34*side+.045*(1-up):.018+.355*side+.012*(1-up))*Math.exp(-sq((d+.85)/1.55));
                    if(coverage==0 && outer<.002)continue;
                    double line=Math.exp(-sq((depth-1.45)/sigma))*(dark?1.23:1.39)/sigma;
                    double shoulder=Math.exp(-depth/(dark?up*4+(card?6.8:5.3):6.5+2.5*up));
                    double axial=Math.pow(Math.max(0,1-side),dark?1.42:.94);
                    double filament=bottom+(top-bottom)*up;
                    double along=dx==0?.5:x/w;
                    double key=up*(1-along)+(1-up)*along;
                    base=(float)(axial*(filament*(.94+.12*key)*line+(.138+.049*up)*shoulder)+(dark?0:axial*(.084*line+.062*shoulder))+.045*edge*(1-side));
                    if(!dark)base=(float)Math.min(.95,base);
                    gain=dx==0?filament*.12*(1-2*up)*line:0;
                    double occ=side*(12*Math.exp(-depth/1.8)+3.8*edge)+axial*(2.1+2.7*up)*Math.exp(-sq((depth-16)/10));
                    double roll=depth/13;
                    double shadow=clamp(occ/160+(dark?0:.014*axial*sq(roll)*Math.exp(2-2*roll)));
                    transmission=(float)(coverage*(1-shadow));
                    ink=(float)(shadow*coverage+outer*(1-coverage));
                    reuse=dx==0;
                }
                double shine=cached?(float)(base+gain*(x/w-.5)):base;
                if(!dark)shine=Math.min(.98,shine);
                if(live) {
                    // Source-over factorization of V40. Shading and highlights stay at
                    // display resolution even when the live capture is downsampled.
                    double light=transmission*shine*(dark?.07/.18:1);
                    double alpha=light+ink;
                    double color=dark?.82*39/255+.145*.18/.07:1;
                    int gray=alpha>0?byteValue(color*light/alpha):0;
                    argb[index]=(byteValue(alpha)<<24)|(gray*0x010101);
                    continue;
                }
                double white=transmission*(dark?.82*39/255+.145*shine:wash+(1-wash)*shine);
                double alpha=(dark?transmission*(.82+.07*shine):white)+ink;
                int gray=alpha>0?byteValue(white/alpha):0;
                argb[index]=(byteValue(alpha)<<24)|(gray*0x010101);
            }
        }
        return argb;
    }
}
