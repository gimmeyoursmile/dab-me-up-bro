package dev.dabmeupbro;

import java.util.*;
import static dev.dabmeupbro.CameraMotion.Change.*;
import static dev.dabmeupbro.ParkourWire.Kind.*;

final class ParkourChecks {
    static void run() {
        tower();
        sprint();
        stance();
        settings();
        camera();
        eyeContact();
        System.out.println("OK: shoulders, single/repeat boosts, catch geometry, live height settings, camera and manual override");
    }
    private static void tower() {
        var above=new HashMap<Integer,Integer>();
        for (int i=0;i<20;i++) {
            assert ParkourRules.stackable(above,i,i+1);
            above.put(i,i+1);
        }
        assert !ParkourRules.stackable(above,20,0) : "cycle";
        assert !ParkourRules.stackable(above,0,21) && !ParkourRules.stackable(above,21,1);
        above.remove(9);
        assert ParkourRules.stackable(above,20,0) : "two independent towers can join";
        assert ParkourRules.onShoulders(.25,-.1,.6,.6);
        assert !ParkourRules.onShoulders(.4,.4,.6,.6) : "diagonal step off";

        var sitting=new ParkourAnim.Clip(SEAT,500,500);
        var middle=ParkourAnim.shoulders(sitting,sitting);
        assert middle.legs()==1 && middle.arms()==1 && middle.rightLeg().xRot()<-.5;
        assert ParkourAnim.shoulders(null,sitting).legs()==0 : "carrier can walk";
        for (int t=0;t<=10;t++) {
            var standing=new ParkourAnim.Clip(STAND,500+t,t);
            var holder=ParkourAnim.shoulders(sitting,standing);
            assert holder.arms()==1 && holder.rightArm().xRot()<=middle.rightArm().xRot();
            assert holder.rightLeg().equals(middle.rightLeg());
            if (t==0) assert holder.equals(middle) : "no grip reset at dismount";
            if (t==10) assert ParkourAnim.shoulders(standing,null).rightLeg().xRot()==0;
        }
        for (var kind:ParkourWire.Kind.values()) {
            var state=new ParkourWire(kind,81,kind==READY || kind==CLEAR ? 81 : 93,TrialWire.HUD|TrialWire.ANIM);
            assert state.equals(ParkourWire.read(state.encode()));
        }
        assert ParkourWire.read(new byte[9])==null;
        assert ParkourWire.read(new ParkourWire(SEAT,4,4,0).encode())==null;
        assert ParkourWire.read(new ParkourWire(READY,4,6,0).encode())==null;
        assert ParkourWire.read(new ParkourWire(READY,4,4,TrialWire.MAP).encode())==null;
    }

    private static double apex(double velocity) {
        double y=0;
        while (velocity>0) { y+=velocity; velocity=(velocity-.08)*.98; }
        return y;
    }
    private static void sprint() {
        var config=new Features();
        config.load(key->null);
        var runner=new ParkourRules.RunUp(0,0);
        for (int i=1;i<=8;i++) assert runner.step(.25*i,0,2,0,false,config)==null : "walking";
        for (int i=1;i<=8;i++) assert runner.step(2+.25*i,0,2,0,true,config)==null : "running away";
        assert runner.step(4,0,4.5,0,true,config)==null : "helper moved";
        assert runner.step(4,.25,4.5,0,true,config)==null : "running past";
        var nearby=new ParkourRules.RunUp(1.4,0);
        assert nearby.step(1.15,0,0,0,true,config)==null;
        var shortRun=nearby.step(.9,0,0,0,true,config);
        assert shortRun!=null && apex(shortRun.y())>2 && apex(shortRun.y())<3;
        nearby.served();
        for (double x:new double[]{.66,.43,.20,.44,.68}) assert nearby.step(x,0,0,0,true,config)==null : "second kick without leaving";
        nearby.step(1.65,0,0,0,true,config);
        assert nearby.step(.95,0,0,0,true,config)!=null : "new run after leaving";
        for (double angle:new double[]{0,.6,Math.PI,-2.5}) {
            double dx=.27*Math.cos(angle), dz=.27*Math.sin(angle);
            var run=new ParkourRules.RunUp(12*dx,12*dz);
            for (int i=11;i>=4;i--) assert run.step(i*dx,i*dz,0,0,true,config)==null : "out of contact";
            var kick=run.step(3*dx,3*dz,0,0,true,config);
            assert kick!=null && Math.abs(kick.x()+.34*Math.cos(angle))<1e-7 && Math.abs(kick.z()+.34*Math.sin(angle))<1e-7;
            assert apex(kick.y())>3 && apex(kick.y())<3.2 : "clear a three-block wall";
        }
        for (double height:new double[]{1,3,5.5,12,32}) {
            var run=new ParkourRules.RunUp(3,0);
            for (int i=11;i>4;i--) assert run.step(i*.25,0,0,0,true,config)==null;
            config.load(k->k.equals("boost.height") ? height : null);
            double result=apex(run.step(1,0,0,0,true,config).y());
            assert result>height && result<height+.2 : "new setting must apply mid-run";
        }
        var wind=new ParkourAnim.Clip(RUN,20,10);
        var push=new ParkourAnim.Clip(LAUNCH,30,4);
        assert ParkourAnim.helper(push).rightArm().xRot()<ParkourAnim.helper(wind).rightArm().xRot()-1;
        assert ParkourAnim.runner(push).rightLeg().xRot()<- .5f;
        var absorb=new ParkourAnim.Clip(CATCH,27,3);
        assert ParkourAnim.helper(absorb).lift()<-.2 && ParkourAnim.runner(absorb).lift()<0;
    }
    private static void stance() {
        var tap=new ParkourRules.Stance(true,1);
        tap.release();
        assert tap.live(9000,false) && tap.ready();
        tap.serve();
        assert !tap.live(9001,false) && !tap.ready();
        var held=new ParkourRules.Stance(true,5);
        held.serve();
        assert held.live(6,true) && !held.ready();
        for (int i=9;i<=89;i+=4) {
            held.pulse(i);
            assert held.live(i,true) && held.ready();
            held.serve();
        }
        assert !held.live(90,false) : "letting go of Shift ends the series";
        var lost=new ParkourRules.Stance(true,1);
        lost.pulse(4);
        assert !lost.live(20,true) : "lost release packet";
        var mouse=new ParkourRules.Stance(true,0);
        mouse.pulse(4); mouse.release();
        assert !mouse.live(5,true);
        var vanilla=new ParkourRules.Stance(false,0);
        vanilla.pulse(4); vanilla.serve();
        assert !vanilla.live(5,true);
        assert ParkourRules.crossesHands(.3,4,.1,.45,.01,.35,7,1) : "fast descent";
        assert !ParkourRules.crossesHands(0,1.25,0,0,1.16,0,.04,1) : "ordinary jump";
        assert !ParkourRules.crossesHands(0,.8,0,0,1.5,0,3,1) : "ascending";
        assert !ParkourRules.crossesHands(.9,3,.8,.9,.1,.8,4,1) : "near miss";
        assert ParkourRules.crossesHands(.9,3,.8,.9,.1,.8,4,1.3);
    }
    private static void settings() {
        var keys=new HashSet<String>();
        for (var s:Setting.values()) {
            assert keys.add(s.key) && Setting.find(s.key)==s;
            assert s.parse("reset").equals(s.initial);
            if (!s.toggle()) {
                assert s.adjust(s.initial,-100000).equals(s.parse(Setting.number(s.min)));
                assert s.adjust(s.initial,100000).equals(s.parse(Setting.number(s.max)));
            }
        }
        assert Setting.HEIGHT.parse("5,5").equals(5.5);
        assert Setting.REPEAT.parse("off").equals(false);
        for (var bad:List.of("-1","NaN","33","Infinity","oops")) {
            try { Setting.HEIGHT.parse(bad); throw new AssertionError(bad); } catch (IllegalArgumentException expected) {}
        }
        var f=new Features();
        f.load(Map.of("features.boost",false,"features.downed",false)::get);
        assert !f.boost && !f.repeat && !f.catchFalls && !f.sos && f.pings;
        f.load(Map.of("enabled",false)::get);
        assert f.flags==0 && !f.downed && !f.shoulders;
        f.load(k->null);
        assert f.repeat && f.catchFalls && f.height==3 && f.sos && f.downed;
    }

    private static void camera() {
        var c=new CameraMotion();
        assert c.tick(0,true,false,true,false)==BACK;
        assert !c.turn(10,10) : "offers don't intercept aiming";
        assert c.zoom(0)==0 && c.zoom(110)>.45f && c.zoom(110)<.55f;
        assert c.tick(300,false,true,true,true)==NONE && c.zoom(300)==1;
        c.startOrbit(0);
        assert c.turn(2400,1000) && c.pitch(610,-45)==82;
        assert Math.abs(DabAnim.wrapDegrees(c.yawOffset(610)-36))<.001 : "one full orbit";
        assert c.tick(650,false,true,false,false)==NONE;
        assert !c.turn(20,20) && Math.abs(c.yawOffset(650)-36)<.001 : "return by shortest arc";
        float during=c.zoom(700);
        assert c.tick(700,false,true,true,false)==NONE && c.zoom(700)==during : "no cut on handoff";
        assert c.tick(1100,false,true,false,false)==NONE;
        assert c.tick(1400,false,true,false,false)==RESTORE && !c.owns();
        assert c.pitch(1400,35)==35 && c.yawOffset(1400)==0;
        assert c.tick(1700,true,false,true,false)==BACK;
        assert c.tick(2000,false,false,true,false)==NONE && !c.owns() : "manual F5 to front";
        assert !c.turn(100,100);
        assert c.tick(2200,true,false,true,false)==NONE : "manual F5 back to first";
        assert c.tick(2500,true,false,false,false)==NONE;
        assert c.tick(2700,false,true,true,false)==NONE && !c.owns() : "already third-person";
        assert c.tick(3200,false,true,false,false)==NONE;
    }

    private static void eyeContact() {
        var qte=DabAnim.Focus.begin(null,2,0,60);
        assert qte.weight(0)==0 && qte.weight(90)>0 && qte.weight(160)==1;
        var strike=DabAnim.Focus.begin(qte.stop(2950),2,2951,34);
        assert strike.weight(2951)==1 : "don't turn away between QTE and clap";
        assert strike.stop(3000).weight(3100)==.5f && strike.stop(3000).expired(3200);
        for (var kind:List.of(CoopWire.Kind.DAB_CLAP,CoopWire.Kind.DAB_QTE,CoopWire.Kind.DAB_OVERLOAD)) {
            for (boolean actor:new boolean[]{true,false}) for (float t:new float[]{.13f,.3f,.48f,.58f,.72f}) {
                var pose=DabAnim.pose(kind,t,70,actor);
                for (int body=-540;body<=540;body+=15) {
                    float sign=actor ? 1 : -1;
                    var gaze=DabAnim.facing(sign*1.45f,sign*.5f,sign*.36f,body,body%75,body%90,pose,1);
                    assert Math.abs(gaze.headYaw())<30 && Math.abs(gaze.pitch())<54;
                    // Project the animated head's forward vector back into world space. It
                    // should still intersect the other face even at the peak of the wind-up.
                    double yaw=Math.toRadians(gaze.headYaw()), pitch=Math.toRadians(gaze.pitch());
                    double roll=pose.head().zRot()+Math.toRadians(pose.roll()), lean=Math.toRadians(-pose.lean());
                    double x=Math.sin(yaw)*Math.cos(pitch), y=-Math.sin(pitch), z=-Math.cos(yaw)*Math.cos(pitch);
                    double right=x*Math.cos(roll)-y*Math.sin(roll), vertical=x*Math.sin(roll)+y*Math.cos(roll);
                    double up=vertical*Math.cos(lean)-z*Math.sin(lean), forward=-(vertical*Math.sin(lean)+z*Math.cos(lean));
                    double turn=Math.toRadians(body+gaze.turn());
                    double dx=-right*Math.cos(turn)-forward*Math.sin(turn), dz=forward*Math.cos(turn)-right*Math.sin(turn);
                    double align=sign*(dx*1.45+up*.5+dz*.36)/Math.sqrt(1.45*1.45+.25+.36*.36);
                    assert align>.9995 : "look missed partner: "+kind+" "+body+" "+align;
                }
            }
        }
        assert DabAnim.facing(0,1,0,0,25,15,DabAnim.Pose.ZERO,1).equals(new DabAnim.Facing(0,25,15));
        assert Math.abs(DabAnim.facing(.05f,4,0,0,0,0,DabAnim.Pose.ZERO,1).pitch())<=54;
    }
}
