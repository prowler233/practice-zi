package com.yibi.practice;

import org.junit.Test;
import static org.junit.Assert.*;

public class PenInputTest {
    @Test public void constantWidthAndFingerDrawingStayUnchanged(){
        for(float p:new float[]{0,.2f,.8f,1,2}){assertEquals(1,PenInput.pressure(p,false,true),0);assertEquals(1,PenInput.pressure(p,true,false),0);}
    }
    @Test public void preservesExistingPressureResponseAndRejectsInvalidInput(){
        assertEquals(.55f,PenInput.pressure(0,true,true),.0001f);
        assertEquals(.55f+.5f*1.1f,PenInput.pressure(.5f,true,true),.0001f);
        assertEquals(1.8f,PenInput.pressure(5,true,true),.0001f);
        assertEquals(1,PenInput.pressure(Float.NaN,true,true),0);
    }
    @Test public void liftedPenDoesNotCreateAnArtificialNarrowTail(){
        assertEquals(1.2f,PenInput.releasePressure(0,1.2f,true,true),0);
        assertEquals(PenInput.pressure(.3f,true,true),PenInput.releasePressure(.3f,1.2f,true,true),0);
        assertEquals(1,PenInput.releasePressure(0,1.2f,false,true),0);
    }
    @Test public void ribbonFollowsRawEndpointsWithContinuousWidths(){
        float[] quad=new float[8];assertTrue(PenInput.quad(10,20,30,20,2,4,quad));
        assertEquals(10,(quad[0]+quad[6])/2,0);assertEquals(20,(quad[1]+quad[7])/2,0);
        assertEquals(30,(quad[2]+quad[4])/2,0);assertEquals(20,(quad[3]+quad[5])/2,0);
        assertEquals(4,Math.abs(quad[7]-quad[1]),0);assertEquals(8,Math.abs(quad[5]-quad[3]),0);
        float signedArea=0;for(int i=0;i<4;i++){int next=(i+1)%4;signedArea+=quad[i*2]*quad[next*2+1]-quad[next*2]*quad[i*2+1];}assertTrue(signedArea>0);
    }
    @Test public void coincidentPointsDoNotCreateNaNGeometry(){assertFalse(PenInput.quad(20,20,20,20,1,2,new float[8]));}
}
