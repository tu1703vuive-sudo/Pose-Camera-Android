package vn.posecamera.nativeapp
import org.junit.Test
import org.junit.Assert.*
class PoseMathTest {
    private fun pose():List<Joint> {
        val p=MutableList(33){Joint(.5f,.5f)}
        mapOf(11 to Joint(.35f,.3f),12 to Joint(.65f,.3f),13 to Joint(.27f,.45f),14 to Joint(.73f,.45f),15 to Joint(.25f,.58f),16 to Joint(.75f,.58f),23 to Joint(.40f,.60f),24 to Joint(.60f,.60f),25 to Joint(.39f,.78f),26 to Joint(.61f,.78f),27 to Joint(.38f,.96f),28 to Joint(.62f,.96f),31 to Joint(.35f,.99f),32 to Joint(.65f,.99f)).forEach{(i,v)->p[i]=v}; return p
    }
    @Test fun identical(){assertEquals(100,PoseMath.score(pose(),pose()))}
    @Test fun invariantToTranslationAndScale(){assertEquals(100,PoseMath.score(pose(),pose().map{it.copy(x=it.x*1.7f+3,y=it.y*1.7f-2)}))}
    @Test fun differentPose(){val p=pose().toMutableList();p[13]=Joint(.3f,.15f);p[15]=Joint(.3f,.0f);p[14]=Joint(.7f,.15f);p[16]=Joint(.7f,.0f);assertTrue(PoseMath.score(pose(),p)!!<85)}
    @Test fun missingLandmarks(){assertNull(PoseMath.score(pose(),pose().map{it.copy(confidence=.1f)}))}
    @Test fun mirrorTwice(){val original=pose();val twice=PoseMath.mirror(PoseMath.mirror(original));original.zip(twice).forEach{(a,b)->assertEquals(a.x,b.x,1e-6f);assertEquals(a.y,b.y,1e-6f)}}
}
