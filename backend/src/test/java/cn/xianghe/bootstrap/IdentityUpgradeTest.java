package cn.xianghe.bootstrap;

import java.util.List;
import cn.xianghe.bootstrap.IdentityUpgrade.Sample;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class IdentityUpgradeTest {
    @Test void familyFollowsActiveOriginalDemoStaysOnly() {
        var a=new Sample(1,1,"A","a");
        var b=new Sample(2,2,"B","b");
        var c=new Sample(4,4,"C","c");
        var d=new Sample(5,5,"D","d");
        var again=new Sample(1,68,"A","a");
        assertEquals(List.of(1L,2L),IdentityUpgrade.demoParents(List.of(a,b,c,d)));
        assertEquals(List.of(4L,5L),IdentityUpgrade.demoParents(List.of(b,c,d)));
        assertEquals(List.of(),IdentityUpgrade.demoParents(List.of(again,b,c)));
    }
}
