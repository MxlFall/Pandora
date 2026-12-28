package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraPackagePlanTest {
    private fun part(name:String,split:String?=null,version:Long=7,abi:Set<String> = emptySet(),configFor:String?=null,min:Int=23,pkg:String="com.pandora.fixture",required:List<String> = emptyList(),splitRequired:Boolean=false)=
        PandoraPackagePlan.Part(name,100,PandoraPackageManifest.Info(pkg,split,version,"1.0",min,35,configFor,required,splitRequired,"Fixture"),abi)
    @Test fun findsRealBaseAndKeepsFeatureDependencies(){
        val base=part("anything.apk",required=listOf("feature"),splitRequired=true)
        val feature=part("odd-name.apk","feature")
        val arm=part("arm.apk","feature.config.arm64_v8a",abi=setOf("arm64-v8a"),configFor="feature")
        val x86=part("x86.apk","feature.config.x86_64",abi=setOf("x86_64"),configFor="feature")
        val plan=PandoraPackagePlan.makePlan(listOf(arm,feature,base,x86),emptyList(),29,listOf("x86_64"))
        assertNull(plan.issue);assertEquals(listOf(base,feature,x86),plan.selected);assertEquals(listOf("arm.apk"),plan.skipped)
    }
    @Test fun rejectsMixedVersionsAndAmbiguousBases(){
        val base=part("a.apk")
        assertTrue(runCatching{PandoraPackagePlan.makePlan(listOf(base,part("b.apk")),emptyList(),29,listOf("x86_64"))}.isFailure)
        assertTrue(runCatching{PandoraPackagePlan.makePlan(listOf(base,part("b.apk","config.en",version=8)),emptyList(),29,listOf("x86_64"))}.isFailure)
        assertTrue(runCatching{PandoraPackagePlan.makePlan(listOf(base,part("b.apk","config.en",pkg="com.other.app")),emptyList(),29,listOf("x86_64"))}.isFailure)
        assertTrue(runCatching{PandoraPackagePlan.makePlan(listOf(base,part("b.apk","config.en"),part("c.apk","config.en")),emptyList(),29,listOf("x86_64"))}.isFailure)
    }
    @Test fun compatAndObbAreExplicit(){
        val base=part("base.apk",min=32,required=listOf("feature"))
        assertTrue(PandoraPackagePlan.makePlan(listOf(base),emptyList(),29,listOf("arm64-v8a")).issue!!.contains("32"))
        assertTrue(PandoraPackagePlan.makePlan(listOf(base),emptyList(),35,listOf("arm64-v8a")).issue!!.contains("feature"))
        val native=part("base.apk",abi=setOf("arm64-v8a"))
        assertNotNull(PandoraPackagePlan.makePlan(listOf(native),emptyList(),35,listOf("x86_64")).issue)
        val plan=PandoraPackagePlan.makePlan(listOf(native),listOf("Android/obb/com.pandora.fixture/main.7.com.pandora.fixture.obb"),35,listOf("arm64-v8a"))
        assertNull(plan.issue);assertEquals(1,plan.obb.size)
    }
    @Test fun rejectsTruncatedAndRandomManifests(){
        assertTrue(runCatching{PandoraPackageManifest.parse(byteArrayOf(3,0,8,0,8,0,0,0))}.isFailure)
        assertTrue(runCatching{PandoraPackageManifest.parse(ByteArray(100))}.isFailure)
    }
}
