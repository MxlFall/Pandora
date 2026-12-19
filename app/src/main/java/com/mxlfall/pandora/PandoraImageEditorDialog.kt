package com.mxlfall.pandora

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

internal class PandoraImageEditorDialog(
    private val context:Context,
    private val source:File,
    private val pathJson:String,
    private val modified:Long,
    private val size:Long,
    private val original:android.graphics.Bitmap,
    private val save:(JSONObject,(File?)->Unit)->Unit
){
    private enum class EditorTool{TRANSFORM,CROP,FILTER,DRAW,RESIZE}
    private val palette=PandoraPalettes.get(context)
    private val editor=PandoraImageEditorView(context)
    private var dialog:AlertDialog?=null
    private var options=LinearLayout(context)
    private var tool=EditorTool.TRANSFORM
    private var ratioChoice=0
    private var saving=false
    private var savedFile:File?=null
    private var saveButton:Button?=null
    private var shareButton:Button?=null
    private var qualityPanel:LinearLayout?=null
    private var formatSpinner:Spinner?=null
    private var qualityBar:SeekBar?=null

    private fun dp(value:Int)=(value*context.resources.displayMetrics.density+.5f).toInt()
    private fun text(value:String,size:Float=14f)=TextView(context).apply{
        text=value;textSize=size*PandoraPalettes.textScale(context);setTextColor(palette.bright);setPadding(0,dp(4),0,dp(4))
    }
    private fun button(value:String,click:()->Unit)=Button(context).apply{
        text=value;isAllCaps=false;textSize=12f*PandoraPalettes.textScale(context);setTextColor(palette.bright)
        minHeight=dp(44);minimumHeight=dp(44);setOnClickListener{click()}
    }
    private fun row(vararg views:View):LinearLayout=LinearLayout(context).apply{
        orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL
        views.forEach{addView(it,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))}
    }
    private fun spinner(items:List<String>,selected:Int,onSelect:(Int)->Unit):Spinner{
        val view=Spinner(context)
        view.adapter=ArrayAdapter(context,android.R.layout.simple_spinner_dropdown_item,items)
        view.setSelection(selected.coerceIn(items.indices))
        var previous=selected.coerceIn(items.indices)
        view.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener{
            override fun onNothingSelected(parent:android.widget.AdapterView<*>?){}
            override fun onItemSelected(parent:android.widget.AdapterView<*>?,view:View?,position:Int,id:Long){
                if(position==previous)return
                previous=position;onSelect(position)
            }
        }
        return view
    }
    private fun slider(parent:LinearLayout,name:String,lower:Int,upper:Int,value:Int,onChange:(Int)->Unit){
        val caption=text(name+": "+value,13f)
        val bar=SeekBar(context).apply{max=upper-lower;progress=(value-lower).coerceIn(0,upper-lower);contentDescription=name}
        bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(seekBar:SeekBar){}
            override fun onProgressChanged(seekBar:SeekBar,progress:Int,fromUser:Boolean){caption.text=name+": "+(progress+lower)}
            override fun onStopTrackingTouch(seekBar:SeekBar){onChange(seekBar.progress+lower)}
        })
        parent.addView(caption);parent.addView(bar)
    }
    private fun numberEdit(value:Int)=EditText(context).apply{
        inputType=InputType.TYPE_CLASS_NUMBER;maxLines=1;setText(value.toString());setSelection(text.length);hint="0"
    }
    private fun addButtonRow(vararg buttons:Button){
        val row=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL}
        buttons.forEach{row.addView(it,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))}
        options.addView(row)
    }

    fun show(){
        editor.original=original
        editor.setPadding(dp(8),dp(8),dp(8),dp(8))
        val root=LinearLayout(context).apply{
            orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(8),dp(12),dp(12));setBackgroundColor(palette.background)
            layoutParams=ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
        }
        root.addView(editor,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
        val toolNames=listOf("Transformar","Recorte","Filtros","Desenho","Redimensionar")
        val toolRow=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL}
        toolNames.forEachIndexed{index,name->
            val item=button(name){selectTool(EditorTool.values()[index])}
            item.tag=index;toolRow.addView(item,LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val toolScroll=HorizontalScrollView(context).apply{isFillViewport=true;addView(toolRow)}
        root.addView(toolScroll,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT))
        options=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL}
        val optionsScroll=ScrollView(context).apply{addView(options)}
        root.addView(optionsScroll,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(270)))
        root.addView(buildOutputPanel())
        val actions=row(
            button("Cancelar"){dialog?.dismiss()},
            button("Salvar cópia"){saveCopy()},
            button("Compartilhar"){shareSaved()}
        )
        saveButton=actions.getChildAt(1) as Button
        shareButton=actions.getChildAt(2) as Button
        shareButton?.isEnabled=false;shareButton?.alpha=.4f
        root.addView(actions)
        dialog=AlertDialog.Builder(context).setTitle("Editor de imagem").setView(root).create()
        dialog?.setOnDismissListener{editor.release();original.recycle()}
        dialog?.show()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
        selectTool(EditorTool.TRANSFORM)
    }

    private fun buildOutputPanel():LinearLayout{
        val panel=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL}
        formatSpinner=spinner(listOf("PNG · sem perdas","JPEG · fundo branco"),0){position->
            qualityPanel?.visibility=if(position==1)View.VISIBLE else View.GONE
        }
        panel.addView(text("Formato de saída",13f));panel.addView(formatSpinner)
        qualityPanel=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;visibility=View.GONE}
        panel.addView(qualityPanel)
        qualityBar=SeekBar(context).apply{max=99;progress=94;contentDescription="Qualidade JPEG"}
        qualityPanel?.addView(text("Qualidade JPEG: 95",13f))
        qualityPanel?.addView(qualityBar)
        qualityBar?.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(seekBar:SeekBar){}
            override fun onProgressChanged(seekBar:SeekBar,progress:Int,fromUser:Boolean){qualityPanel?.getChildAt(0)?.let{(it as TextView).text="Qualidade JPEG: "+(progress+1)}}
            override fun onStopTrackingTouch(seekBar:SeekBar){}
        })
        panel.addView(text("Prévia reduzida. O original permanece intacto; metadados compatíveis são preservados quando possível.",12f))
        return panel
    }

    private fun selectTool(value:EditorTool){
        tool=value
        editor.changeTool(when(value){EditorTool.CROP->PandoraImageEditorView.Tool.CROP;EditorTool.DRAW->PandoraImageEditorView.Tool.DRAW;else->PandoraImageEditorView.Tool.NONE})
        options.removeAllViews()
        when(value){
            EditorTool.TRANSFORM->showTransformOptions()
            EditorTool.CROP->showCropOptions()
            EditorTool.FILTER->showFilterOptions()
            EditorTool.DRAW->showDrawOptions()
            EditorTool.RESIZE->showResizeOptions()
        }
    }

    private fun showTransformOptions(){
        options.addView(text("Rotação e espelhamento"))
        addButtonRow(button("Girar esquerda"){editor.rotate(-90)},button("Girar direita"){editor.rotate(90)},button("Girar 180°"){editor.rotate(180)})
        addButtonRow(button("Espelhar horizontal"){editor.flip(true)},button("Espelhar vertical"){editor.flip(false)})
        options.addView(button("Restaurar transformação"){editor.resetTransform()})
        options.addView(text("As operações permanecem ativas na prévia e na cópia exportada.",13f))
    }

    private fun showCropOptions(){
        val ratios=listOf("Livre","1:1","4:3","16:9","2:3","3:2","9:16","16:10","Personalizado")
        options.addView(text("Proporção do recorte",13f))
        options.addView(spinner(ratios,ratioChoice){index->
            ratioChoice=index
            when(index){
                0->editor.applyCropRatio(null)
                1->editor.applyCropRatio(1.0)
                2->editor.applyCropRatio(4.0/3)
                3->editor.applyCropRatio(16.0/9)
                4->editor.applyCropRatio(2.0/3)
                5->editor.applyCropRatio(3.0/2)
                6->editor.applyCropRatio(9.0/16)
                7->editor.applyCropRatio(16.0/10)
                else->showCustomRatio()
            }
        })
        options.addView(button("Centralizar recorte"){editor.centerCrop()})
        options.addView(text("Arraste o retângulo. No modo livre, use os cantos para redimensionar.",13f))
    }

    private fun showCustomRatio(){
        val width=numberEdit(16);val height=numberEdit(9)
        width.hint="Largura";height.hint="Altura"
        val panel=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;setPadding(dp(16),dp(8),dp(16),dp(8))}
        panel.addView(width,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f));panel.addView(height,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))
        AlertDialog.Builder(context).setTitle("Proporção personalizada").setView(panel).setNegativeButton("Cancelar",null).setPositiveButton("Aplicar"){_,_->
            val w=width.text.toString().toDoubleOrNull();val h=height.text.toString().toDoubleOrNull()
            if(w!=null&&h!=null&&w.isFinite()&&h.isFinite()&&w>0&&h>0){ratioChoice=8;editor.applyCropRatio(w/h)}else Toast.makeText(context,"Informe dois números maiores que zero.",Toast.LENGTH_SHORT).show()
        }.show()
    }

    private fun showFilterOptions(){
        val filters=listOf("none","gray","sepia","cold","warm","soft","contrast")
        val labels=listOf("Original","Preto e branco","Sépia","Frio","Quente","Suave","Contraste")
        val selected=filters.indexOf(editor.spec.filter).coerceAtLeast(0)
        options.addView(text("Filtro",13f))
        options.addView(spinner(labels,selected){index->editor.spec=editor.spec.copy(filter=filters[index])})
        val adjustments=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL}
        slider(adjustments,"Brilho",-100,100,editor.spec.brightness){editor.spec=editor.spec.copy(brightness=it)}
        slider(adjustments,"Contraste",-100,100,editor.spec.contrast){editor.spec=editor.spec.copy(contrast=it)}
        slider(adjustments,"Saturação",0,200,editor.spec.saturation){editor.spec=editor.spec.copy(saturation=it)}
        options.addView(adjustments)
    }

    private fun showDrawOptions(){
        options.addView(text("Toque e arraste sobre a imagem para desenhar.",13f))
        options.addView(button("Escolher cor"){
            val colors=listOf(Color.BLACK,Color.WHITE,0xffff5555.toInt(),0xff55ff55.toInt(),0xff5555ff.toInt(),0xffffcc00.toInt(),0xffff00ff.toInt(),0xff00ffff.toInt())
            val names=listOf("Preto","Branco","Vermelho","Verde","Azul","Amarelo","Magenta","Ciano")
            AlertDialog.Builder(context).setTitle("Cor do desenho").setSingleChoiceItems(names.toTypedArray(),0){picker,which->
                editor.changeDrawColor(colors[which]);picker.dismiss()
            }.show()
        })
        val brush=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL}
        slider(brush,"Espessura",1,100,(editor.drawWidth*1000).roundToInt().coerceIn(1,100)){editor.changeDrawWidth(it/1000f)}
        options.addView(brush)
        addButtonRow(button("Desfazer"){
            if(editor.spec.strokes.isNotEmpty())editor.spec=editor.spec.copy(strokes=editor.spec.strokes.dropLast(1))
        },button("Limpar desenho") {editor.spec=editor.spec.copy(strokes=emptyList())})
    }

    private fun baseSize():Pair<Int,Int>{
        val spec=editor.spec.copy(resizeWidth=null,resizeHeight=null)
        return PandoraImageEditorEngine.outputSize(original.width,original.height,spec)
    }
    private fun showResizeOptions(){
        val base=baseSize()
        val width=numberEdit(editor.spec.resizeWidth?:base.first)
        val height=numberEdit(editor.spec.resizeHeight?:base.second)
        width.hint="Largura";height.hint="Altura"
        val keep=CheckBox(context).apply{text="Manter proporção";isChecked=editor.spec.keepAspectRatio;setTextColor(palette.bright)}
        var updating=false
        fun updatedWidth(value:Int?):Int?{
            if(!keep.isChecked||value==null)return value
            val current=baseSize()
            return maxOf(1,(value.toDouble()*current.second/current.first).roundToInt())
        }
        fun updatedHeight(value:Int?):Int?{
            if(!keep.isChecked||value==null)return value
            val current=baseSize()
            return maxOf(1,(value.toDouble()*current.first/current.second).roundToInt())
        }
        fun setFields(newWidth:Int?,newHeight:Int?){
            updating=true
            newWidth?.let{width.setText(it.toString())};newHeight?.let{height.setText(it.toString())}
            updating=false
        }
        fun watchWidth(){
            if(updating)return
            val value=width.text.toString().toIntOrNull()
            val calculated=updatedWidth(value)
            editor.spec=editor.spec.copy(resizeWidth=value,resizeHeight=if(keep.isChecked)calculated else height.text.toString().toIntOrNull())
            if(keep.isChecked&&calculated!=null)setFields(null,calculated)
        }
        fun watchHeight(){
            if(updating)return
            val value=height.text.toString().toIntOrNull()
            val calculated=updatedHeight(value)
            editor.spec=editor.spec.copy(resizeWidth=if(keep.isChecked)calculated else width.text.toString().toIntOrNull(),resizeHeight=value)
            if(keep.isChecked&&calculated!=null)setFields(calculated,null)
        }
        width.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){}
            override fun afterTextChanged(s:Editable?){watchWidth()}
        })
        height.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){}
            override fun afterTextChanged(s:Editable?){watchHeight()}
        })
        keep.setOnCheckedChangeListener{_,checked->
            editor.spec=editor.spec.copy(keepAspectRatio=checked)
            if(checked)watchWidth()
        }
        options.addView(text("Dimensões da cópia",13f))
        options.addView(row(width,height))
        options.addView(keep)
        options.addView(text("A prévia segue a proporção; a exportação respeita o limite de memória do aparelho.",13f))
    }

    private fun buildRequest():JSONObject{
        val spec=editor.spec
        val request=JSONObject().put("paths",JSONArray().put(JSONArray(pathJson))).put("mode","composed")
            .put("rotation",spec.rotation).put("flipHorizontal",spec.flipHorizontal).put("flipVertical",spec.flipVertical)
            .put("filter",spec.filter).put("brightness",spec.brightness).put("contrast",spec.contrast).put("saturation",spec.saturation)
            .put("keepAspectRatio",spec.keepAspectRatio)
        spec.crop?.let{crop->request.put("crop",JSONObject().put("left",crop.left).put("top",crop.top).put("right",crop.right).put("bottom",crop.bottom))}
        spec.resizeWidth?.let{request.put("resizeWidth",it)};spec.resizeHeight?.let{request.put("resizeHeight",it)}
        val strokes=JSONArray()
        for(stroke in spec.strokes){
            val points=JSONArray()
            for(point in stroke.points)points.put(JSONArray().put(point.x).put(point.y))
            strokes.put(JSONObject().put("color",stroke.color).put("width",stroke.width).put("points",points))
        }
        request.put("strokes",strokes)
        val format=formatSpinner?.selectedItemPosition?:0
        request.put("ext",if(format==1)"jpg"else "png").put("quality",(qualityBar?.progress?:94)+1)
        return request
    }

    private fun saveCopy(){
        if(saving)return
        if(source.length()!=size||source.lastModified()!=modified){Toast.makeText(context,"A imagem mudou. Abra o editor novamente.",Toast.LENGTH_SHORT).show();return}
        saving=true;saveButton?.isEnabled=false;shareButton?.isEnabled=false
        save(buildRequest()){file->
            saving=false
            if(dialog?.isShowing==true){saveButton?.isEnabled=true;savedFile=file;shareButton?.isEnabled=file!=null;shareButton?.alpha=if(file!=null)1f else .4f}
        }
    }

    private fun shareSaved(){
        val file=savedFile?:return
        runCatching{
            val uri=FileProvider.getUriForFile(context,context.packageName+".files",file)
            val mime=if(file.extension.equals("jpg",true))"image/jpeg"else "image/png"
            val intent=Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent,"Compartilhar imagem"))
        }.onFailure{Toast.makeText(context,"Não foi possível compartilhar a cópia.",Toast.LENGTH_SHORT).show()}
    }
}
