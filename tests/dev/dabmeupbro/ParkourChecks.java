package dev.dabmeupbro;

import java.util.*;
import static dev.dabmeupbro.CameraMotion.Change.*;
import static dev.dabmeupbro.ParkourWire.Kind.*;

final class ParkourChecks {
    static void run() {
        tower();
        sprint();
        camera();
        System.out.println("OK: shoulder towers, continuous holds, run-up direction and height, camera transitions and manual override");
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
        var runner=new ParkourRules.RunUp(0,0);
        for (int i=1;i<=8;i++) assert runner.step(.25*i,0,2,0,false)==null : "walking";
        for (int i=1;i<=8;i++) assert runner.step(2+.25*i,0,2,0,true)==null : "running away";
        assert runner.step(4,0,4.5,0,true)==null : "helper moved";
        assert runner.step(4,.25,4.5,0,true)==null : "running past";
        var nearby=new ParkourRules.RunUp(1.4,0);
        assert nearby.step(1.15,0,0,0,true)==null;
        var shortRun=nearby.step(.9,0,0,0,true);
        assert shortRun!=null && apex(shortRun.y())>2 && apex(shortRun.y())<3;
        for (double angle:new double[]{0,.6,Math.PI,-2.5}) {
            double dx=.27*Math.cos(angle), dz=.27*Math.sin(angle);
            var run=new ParkourRules.RunUp(12*dx,12*dz);
            for (int i=11;i>=4;i--) assert run.step(i*dx,i*dz,0,0,true)==null : "out of contact";
            var kick=run.step(3*dx,3*dz,0,0,true);
            assert kick!=null && Math.abs(kick.x()+dx)<1e-7 && Math.abs(kick.z()+dz)<1e-7;
            assert apex(kick.y())>3 && apex(kick.y())<3.2 : "clear a three-block wall";
        }
        var wind=new ParkourAnim.Clip(RUN,20,10);
        var push=new ParkourAnim.Clip(LAUNCH,30,4);
        assert ParkourAnim.helper(push).rightArm().xRot()<ParkourAnim.helper(wind).rightArm().xRot()-1;
        assert ParkourAnim.runner(push).rightLeg().xRot()<- .5f;
    }

    private static void camera() {
        var c=new CameraMotion();
        assert c.tick(0,true,false,true,false)==BACK;
        assert c.zoom(0)==0 && c.zoom(110)>.45f && c.zoom(110)<.55f;
        assert c.tick(300,false,true,true,true)==NONE && c.zoom(300)==1;
        assert c.tick(650,false,true,false,false)==NONE;
        float during=c.zoom(700);
        assert c.tick(700,false,true,true,false)==NONE && c.zoom(700)==during : "no cut on handoff";
        assert c.tick(1100,false,true,false,false)==NONE;
        assert c.tick(1400,false,true,false,false)==RESTORE && !c.owns();
        assert c.tick(1700,true,false,true,false)==BACK;
        assert c.tick(2000,false,false,true,false)==NONE && !c.owns() : "manual F5 to front";
        assert c.tick(2200,true,false,true,false)==NONE : "manual F5 back to first";
        assert c.tick(2500,true,false,false,false)==NONE;
        assert c.tick(2700,false,true,true,false)==NONE && !c.owns() : "already third-person";
        assert c.tick(3200,false,true,false,false)==NONE;
    }
}
