package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraImageEditorEngineTest {
    private fun assertCrop(expected:PandoraEditCrop,actual:PandoraEditCrop?){
        val value=actual?:throw AssertionError("Recorte nulo")
        assertEquals(expected.left,value.left,0.0001f)
        assertEquals(expected.top,value.top,0.0001f)
        assertEquals(expected.right,value.right,0.0001f)
        assertEquals(expected.bottom,value.bottom,0.0001f)
    }

    @Test fun rotationSwapsDimensionsOnlyForRightAngles(){
        assertEquals(1200 to 800,PandoraImageEditorEngine.transformedSize(1200,800,0))
        assertEquals(800 to 1200,PandoraImageEditorEngine.transformedSize(1200,800,90))
        assertEquals(800 to 1200,PandoraImageEditorEngine.transformedSize(1200,800,270))
        assertEquals(1200 to 800,PandoraImageEditorEngine.transformedSize(1200,800,180))
    }

    @Test fun normalizedCropBecomesBoundedPixels(){
        assertEquals(PandoraEditRect(300,200,900,600),PandoraImageEditorEngine.cropPixels(1200,800,PandoraEditCrop(.25f,.25f,.75f,.75f)))
        assertEquals(PandoraEditRect(0,0,1200,800),PandoraImageEditorEngine.cropPixels(1200,800,null))
        val tiny=PandoraImageEditorEngine.cropPixels(100,100,PandoraEditCrop(.001f,.001f,.002f,.002f))
        assertEquals(1,tiny.width)
        assertEquals(1,tiny.height)
    }

    @Test fun cropFollowsRotationAndFlips(){
        val crop=PandoraEditCrop(.1f,.2f,.6f,.8f)
        assertCrop(PandoraEditCrop(.2f,.1f,.8f,.6f),PandoraImageEditorEngine.rotateCrop(crop,1))
        assertCrop(PandoraEditCrop(.4f,.2f,.9f,.8f),PandoraImageEditorEngine.flipCrop(crop,true,false))
        assertCrop(crop,PandoraImageEditorEngine.rotateCrop(PandoraImageEditorEngine.rotateCrop(crop,1),3))
        val transformed=PandoraImageEditorEngine.flipCrop(PandoraImageEditorEngine.rotateCrop(crop,1),true,false)
        assertCrop(crop,PandoraImageEditorEngine.restoreCrop(transformed,90,true,false))
    }

    @Test fun resizeCanUseWidthHeightOrFreeDimensions(){
        assertEquals(800 to 600,PandoraImageEditorEngine.resolveResize(1200,900,800,null,true))
        assertEquals(1000 to 750,PandoraImageEditorEngine.resolveResize(1200,900,null,750,true))
        assertEquals(800 to 750,PandoraImageEditorEngine.resolveResize(1200,900,800,750,false))
        assertEquals(1200 to 900,PandoraImageEditorEngine.resolveResize(1200,900,null,null,true))
    }

    @Test fun composedOutputUsesRotationCropAndPreviewLimit(){
        val spec=PandoraImageEditSpec(rotation=90,crop=PandoraEditCrop(.1f,.3f,.9f,.7f),resizeWidth=800)
        val full=PandoraImageEditorEngine.outputSize(1200,800,spec)
        assertEquals(800 to 600,full)
        val preview=PandoraImageEditorEngine.outputSize(1200,800,spec,400)
        assertEquals(400 to 300,preview)
    }

    @Test fun pixelBudgetBoundsNormalAndExtremeImages(){
        val normal=PandoraImageEditorEngine.fitPixelBudget(4000,3000,1_000_000)
        assertTrue(normal.first.toLong()*normal.second<=1_000_000)
        val extreme=PandoraImageEditorEngine.fitPixelBudget(Int.MAX_VALUE,1,1_000_000)
        assertTrue(extreme.first.toLong()*extreme.second<=1_000_000)
        assertTrue(extreme.first>=1&&extreme.second>=1)
    }

    @Test fun focusTextAndStickerSettingsAreBounded(){
        PandoraImageEditorEngine.validate(PandoraImageEditSpec(focus=65,
            text=PandoraEditText("Pandora",size=0.08f,x=0.25f,y=0.75f),
            sticker=PandoraEditSticker("star",scale=0.2f)))
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(focus=101))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(text=PandoraEditText(" ")))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(text=PandoraEditText("texto",size=0f)))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(sticker=PandoraEditSticker("unknown")))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(sticker=PandoraEditSticker(scale=2f)))}
    }

    @Test fun overlaySettingsAreBounded(){
        PandoraImageEditorEngine.validate(PandoraImageEditSpec(overlay=PandoraEditOverlay("/cache/pandora-editor-overlay-test.img",scale=0.3f,opacity=80)))
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(overlay=PandoraEditOverlay("")))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(overlay=PandoraEditOverlay("/cache/overlay",opacity=101)))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(overlay=PandoraEditOverlay("/cache/overlay",scale=0f)))}
    }

    @Test fun invalidComposedSettingsAreRejected(){
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(rotation=45))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(filter="unknown"))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(crop=PandoraEditCrop(.8f,0f,.2f,1f)))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(resizeWidth=0))}
        assertThrows(IllegalArgumentException::class.java){PandoraImageEditorEngine.validate(PandoraImageEditSpec(strokes=listOf(PandoraEditStroke(0,0f,listOf(PandoraEditPoint(0f,0f))))))}
    }
}
