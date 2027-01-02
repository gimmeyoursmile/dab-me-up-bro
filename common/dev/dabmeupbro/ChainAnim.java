package dev.dabmeupbro;

import static dev.dabmeupbro.TrialWire.*;

/** Absolute model poses. All neighbours solve the same grip from interpolated feet, never camera yaw. */
public final class ChainAnim {
    private ChainAnim() {}
    // AvatarRenderer scales the model by 15/16 after the root rotation. Model +Y points down.
    private static final double PX=.9375/16, FLOOR=1.501*16;
    public record Feet(double x,double y,double z,float scale) {}
    public record Part(float x,float y,float z,float pitch,float yaw,float roll,float stretch) {
        // The axis of an arm's cuboid is offset from its pivot by one pixel (half for slim arms).
        public DabAnim.Joint model(float offset) {
            return new DabAnim.Joint(pitch,yaw,roll,x-offset*(float)Math.cos(roll),y-offset*(float)Math.sin(roll),z);
        }
    }
    public record Pose(float yaw,Part body,Part head,Part rightArm,Part leftArm,Part rightLeg,Part leftLeg,
                       boolean hanging,boolean leftUp) {}

    /** In the local frame: left, up, forward, in blocks. */
    private record Point(double x,double y,double z) {
        Point add(double dx,double dy,double dz) { return new Point(x+dx,y+dy,z+dz); }
        Part part(double pitch,double yaw,double roll) {
            return new Part((float)(x/PX),(float)(FLOOR-y/PX),(float)(-z/PX),
                    (float)pitch,(float)yaw,(float)roll,1);
        }
        Point world(Feet feet,double yaw) {
            double c=Math.cos(yaw), s=Math.sin(yaw);
            return new Point(feet.x+feet.scale*(c*x-s*z),feet.y+feet.scale*y,feet.z+feet.scale*(s*x+c*z));
        }
        Point local(Feet feet,double yaw) {
            double c=Math.cos(yaw), s=Math.sin(yaw), dx=x-feet.x, dz=z-feet.z;
            return new Point((c*dx+s*dz)/feet.scale,(y-feet.y)/feet.scale,(c*dz-s*dx)/feet.scale);
        }
    }

    private record Stance(Point neck,double pitch,double roll,Point high,Point low) {
        Point hip() {
            double height=12*PX*Math.cos(pitch);
            return neck.add(-height*Math.sin(roll),-height*Math.cos(roll),-12*PX*Math.sin(pitch));
        }
    }
    private static Stance stance(int index,int side,double pull) {
        if (index==0) {
            // Feet planted, hips back over solid ground, one shoulder over the drop.
            double pitch=.98-.18*pull;
            Point neck=new Point(0,.575+12*PX*Math.cos(pitch),-.15+12*PX*Math.sin(pitch));
            return new Stance(neck,pitch,0,neck.add(-side*.34,-.045,-.12),neck.add(side*.34,-.12,-.035));
        }
        // Roll the torso under the loaded shoulder. The other shoulder hangs lower; feet stay
        // to the side of the next player's head instead of standing on it.
        Point neck=new Point(-side*.05,1.38+.025*pull,.015);
        return new Stance(neck,-.08+.12*pull,-side*(.59-.065*pull),
                neck.add(side*.36,.125+.02*pull,.015),neck.add(-side*.25,-.335,.03));
    }

    private static Part reach(Point start,Point end) {
        double x=end.x-start.x, y=start.y-end.y, z=start.z-end.z;
        double plane=Math.copySign(Math.hypot(x,y),y);
        double pitch=Math.atan2(z,plane), roll=Math.atan2(-Math.copySign(1,plane)*x,Math.abs(y));
        // Only compensate for the small missing length between rigid vanilla hands. Never
        // stretch across a teleport or an entity that has not finished tracking yet.
        float length=(float)Math.clamp(Math.hypot(plane,z)/(10*PX),.72,1.30);
        return new Part((float)(start.x/PX),(float)(FLOOR-start.y/PX),(float)(-start.z/PX),
                (float)pitch,0,(float)roll,length);
    }
    private static int side(ChainWire line,int index) { return line.leftUp(index) ? 1 : -1; }
    private static Point grip(ChainWire line,Feet[] feet,int upper,int lower,double pull) {
        if (lower>=feet.length || feet[upper]==null || feet[lower]==null) return null;
        double yaw=Math.toRadians(line.yaw());
        int up=side(line,lower), down=upper==0 ? -up : side(line,upper);
        Point a=stance(upper,down,pull).low.world(feet[upper],upper==0 ? yaw : yaw+Math.PI);
        Point b=stance(lower,up,pull).high.world(feet[lower],yaw+Math.PI);
        double x=b.x-a.x, y=b.y-a.y, z=b.z-a.z;
        var mid=a.add(x*.5,y*.5,z*.5);
        // When the helper draws the player close, fold both arms out to the same side of the
        // midpoint. The offset is perpendicular to the shoulders, so both reach equally far.
        double d2=x*x+y*y+z*z, min=.51*Math.min(feet[upper].scale,feet[lower].scale);
        if (d2>=4*min*min) return mid;
        double lx=-up*Math.cos(yaw), lz=-up*Math.sin(yaw);
        double dot=(lx*x+lz*z)/Math.max(1e-8,d2);
        double dx=lx-dot*x, dy=-dot*y, dz=lz-dot*z;
        double amount=Math.sqrt((min*min-d2*.25)/Math.max(1e-8,dx*dx+dy*dy+dz*dz));
        return mid.add(dx*amount,dy*amount,dz*amount);
    }

    /** A single slide over the lip hands the next grip to the helper before the lead steps back. */
    public static Pose pose(ChainWire line,int i,Feet[] feet,double ticks,float catchPhase) {
        boolean handoff=line.mode()==REEL && feet.length>1 && feet[0]!=null && feet[1]!=null
                && feet[1].y>=feet[0].y-.15;
        if (handoff && i==1) return vault(line.yaw()+180,side(line,i));
        int above=i==2 && handoff ? 0 : i-1;
        int below=i==0 && handoff ? 2 : i+1;
        int sign=i==0 ? -side(line,below) : side(line,i);
        double effort=line.mode()==LIFT ? .5-.5*Math.cos(ticks*.52) : line.mode()==REEL ? .85 : 0;
        double catchKick=Math.sin(Math.PI*Math.clamp(catchPhase,0f,1f));
        double wave=Math.sin(ticks*.15+i*1.7);
        var body=stance(i,sign,effort);
        var hip=body.hip();
        float facing=line.yaw()+(i==0 ? 0 : 180);
        double yaw=Math.toRadians(facing);
        Point aboveGrip=i==0 ? null : grip(line,feet,above,i,effort);
        Point belowGrip=grip(line,feet,i,below,effort);
        Point high=aboveGrip!=null ? aboveGrip.local(feet[i],yaw) : i==0
                ? body.high.add(-sign*.08,-.53,-.21) : body.high.add(sign*.07,.58,.04);
        Point low=belowGrip!=null ? belowGrip.local(feet[i],yaw) : i==0
                ? body.low.add(sign*.045,-.47,.35) : body.low.add(-sign*.09,-.57,.08+.025*wave);
        Part upArm=reach(body.high,high), downArm=reach(body.low,low);
        boolean highLeft=i==0 ? sign<0 : sign>0;
        Part head=body.neck.part(i==0 ? .81-.18*effort : -.49-.12*effort+.04*wave,
                sign*(i==0 ? -.14 : -.19),i==0 ? 0 : -sign*.10);
        double kick=.10*wave+.21*effort+.41*catchKick;
        Part rightLeg=hip.add(-.115,0,0).part(i==0 ? .57 : .33+kick,0,i==0 ? .20 : .14-sign*.17);
        Part leftLeg=hip.add(.115,0,0).part(i==0 ? -.57 : -.21-kick*.7,0,i==0 ? -.20 : -.14-sign*.17);
        return new Pose(facing,body.neck.part(body.pitch,0,body.roll),head,highLeft ? downArm : upArm,
                highLeft ? upArm : downArm,rightLeg,leftLeg,i!=0,highLeft);
    }

    private static Pose vault(float yaw,int side) {
        Point hip=new Point(0,.55,-.07), neck=hip.add(0,12*PX*Math.cos(.6),12*PX*Math.sin(.6));
        return new Pose(yaw,neck.part(.6,0,0),neck.part(.12,0,0),
                neck.add(-.30,-.09,-.05).part(-.82,0,.20),neck.add(.30,-.09,-.05).part(-.82,0,-.20),
                hip.add(-.12,0,0).part(side*.78,0,.07),hip.add(.12,0,0).part(-side*.78,0,-.07),false,false);
    }
}
