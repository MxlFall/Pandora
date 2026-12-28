package com.mxlfall.pandora

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
    private val sourceSize:android.util.Size?=null,
    private val overlayPicker:(()->Unit)?=null,
    private val save:(JSONObject,(File?)->Unit)->Unit
){
    private enum class EditorTool{TRANSFORM,FILTER,RESIZE,FOCUS,STICKER,TEXT,OVERLAY,DRAW,NONE}
    private val palette=PandoraPalettes.get(context)
    private val editor=PandoraImageEditorView(context)
    private var dialog:Dialog?=null
    private var options=LinearLayout(context)
    private var optionsScroll:ScrollView?=null
    private var toolScroll:HorizontalScrollView?=null
    private var bottomTitle:TextView?=null
    private var bottomAction:Button?=null
    private var floatingTools:LinearLayout?=null
    private var tool=EditorTool.NONE
    private var ratioChoice=0
    private var saving=false
    private var savedFile:File?=null
    private val saveButtons=mutableListOf<Button>()
    private var shareButton:Button?=null
    private var qualityPanel:LinearLayout?=null
    private var formatSpinner:Spinner?=null
    private var qualityBar:SeekBar?=null
    private var undoButton:Button?=null
    private var redoButton:Button?=null
    private var compareButton:Button?=null
    private val toolButtons=mutableListOf<Pair<EditorTool,Button>>()
    private var initialSpec=PandoraImageEditSpec()
    private var savedSpec:PandoraImageEditSpec?=null
    private var toolStartSpec=PandoraImageEditSpec()
    private var toolStartRatio:Double?=null
    private var history=mutableListOf<PandoraImageEditSpec>()
    private var historyIndex=-1
    private var toolHistorySnapshot:List<PandoraImageEditSpec> = emptyList()
    private var toolHistoryIndexSnapshot=-1
    private var restoringHistory=false
    private var closeAfterSave=false
    var onClosed:(()->Unit)?=null
    private val overlayFiles=mutableSetOf<File>()
    private var overlayStatus:TextView?=null

    private fun dp(value:Int)=(value*context.resources.displayMetrics.density+.5f).toInt()
    private fun rounded(color:Int,radius:Int=10,stroke:Int?=null)=GradientDrawable().apply{
        setColor(color);cornerRadius=dp(radius).toFloat()
        if(stroke!=null)setStroke(dp(1),stroke)
    }
    private fun text(value:String,size:Float=14f)=TextView(context).apply{
        text=value;textSize=size*PandoraPalettes.textScale(context);setTextColor(palette.ink);setPadding(0,dp(4),0,dp(4))
    }
    private fun mutedText(value:String,size:Float=12f)=text(value,size).apply{setTextColor(palette.muted)}
    private fun section(value:String)=text(value,14f).apply{setTextColor(palette.accent);typeface=Typeface.DEFAULT_BOLD}
    private fun styleButton(view:Button,primary:Boolean=false,selected:Boolean=false){
        val filled=primary||selected
        view.setTextColor(if(filled)palette.background else palette.bright)
        val ripple=if(PandoraPalettes.key(context)=="light")0x33000000 else 0x33ffffff
        view.background=RippleDrawable(ColorStateList.valueOf(ripple),rounded(if(filled)palette.accent else palette.card,10,if(filled)null else palette.line),null)
    }
    private fun button(value:String,primary:Boolean=false,click:()->Unit)=Button(context).apply{
        text=value;contentDescription=value;isAllCaps=false;textSize=12f*PandoraPalettes.textScale(context)
        minWidth=dp(48);minimumWidth=dp(48);minimumHeight=dp(48);setPadding(dp(8),0,dp(8),0)
        styleButton(this,primary);setOnClickListener{click()}
    }
    private fun iconButton(resource:Int,description:String,click:()->Unit)=Button(context).apply{
        contentDescription=description;text="";isAllCaps=false;minWidth=dp(48);minimumWidth=dp(48);minimumHeight=dp(48);setPadding(0,0,0,0)
        val icon=context.getDrawable(resource)?.mutate();icon?.setTint(palette.bright);icon?.setBounds(0,0,dp(22),dp(22))
        setCompoundDrawablesRelative(icon,null,null,null);compoundDrawablePadding=0
        styleButton(this);setOnClickListener{click()}
    }
    private fun toolTile(name:String,resource:Int,click:()->Unit)=Button(context).apply{
        text=name;contentDescription=name;isAllCaps=false;gravity=Gravity.CENTER
        textSize=11f*PandoraPalettes.textScale(context);setPadding(dp(3),dp(7),dp(3),dp(5))
        minWidth=dp(48);minimumWidth=dp(48);minimumHeight=dp(48)
        setTextColor(palette.ink);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
        val icon=context.getDrawable(resource)?.mutate()
        icon?.setTint(palette.bright);icon?.setBounds(0,0,dp(26),dp(26))
        setCompoundDrawables(null,icon,null,null);compoundDrawablePadding=dp(4)
        background=RippleDrawable(ColorStateList.valueOf(0x33c6a45e),ColorDrawable(palette.surface),null)
        setOnClickListener{click()}
    }

    private fun row(vararg views:View):LinearLayout=LinearLayout(context).apply{
        orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
        views.forEach{addView(it,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))}
    }
    private fun card():LinearLayout=LinearLayout(context).apply{
        orientation=LinearLayout.VERTICAL;setPadding(dp(8),dp(6),dp(8),dp(6));background=rounded(palette.card,10,palette.line)
    }
    private fun spinner(items:List<String>,selected:Int,onSelect:(Int)->Unit):Spinner{
        val adapter=object:ArrayAdapter<String>(context,android.R.layout.simple_spinner_item,items){
            override fun getView(position:Int,convertView:View?,parent:ViewGroup):View{
                val view=super.getView(position,convertView,parent);(view as? TextView)?.setTextColor(palette.ink);return view
            }
            override fun getDropDownView(position:Int,convertView:View?,parent:ViewGroup):View{
                val view=super.getDropDownView(position,convertView,parent);(view as? TextView)?.setTextColor(palette.ink);return view
            }
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        val view=Spinner(context).apply{
            this.adapter=adapter;setSelection(selected.coerceIn(items.indices));minimumHeight=dp(48);minimumHeight=dp(48)
            background=rounded(palette.card,8,palette.line);setPopupBackgroundDrawable(rounded(palette.card,8,palette.line))
        }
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
        val bar=SeekBar(context).apply{
            max=upper-lower;progress=(value-lower).coerceIn(0,upper-lower);contentDescription=name;minimumHeight=dp(48)
            progressTintList=ColorStateList.valueOf(palette.accent);thumbTintList=ColorStateList.valueOf(palette.bright)
        }
        bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(seekBar:SeekBar){}
            override fun onProgressChanged(seekBar:SeekBar,progress:Int,fromUser:Boolean){caption.text=name+": "+(progress+lower)}
            override fun onStopTrackingTouch(seekBar:SeekBar){onChange(seekBar.progress+lower);changed()}
        })
        parent.addView(caption);parent.addView(bar)
    }
    private fun numberEdit(value:Int)=EditText(context).apply{
        inputType=InputType.TYPE_CLASS_NUMBER;maxLines=1;setText(value.toString());setSelection(text.length);hint="0"
        setTextColor(palette.ink);setHintTextColor(palette.muted);minimumHeight=dp(48);setPadding(dp(8),0,dp(8),0);background=rounded(palette.card,8,palette.line)
    }
    private fun addButtonRow(vararg buttons:Button){
        val row=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL}
        buttons.forEach{row.addView(it,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})}
        options.addView(row)
    }
    private fun changed(){editor.onSpecChanged?.invoke()}

    fun show(){
        editor.original=original
        editor.contentDescription="Imagem editável; use pinça para zoom e arraste para mover"
        editor.setPadding(dp(6),dp(6),dp(6),dp(48))
        initialSpec=editor.spec;history=mutableListOf(initialSpec);historyIndex=0
        editor.onSpecChanged={if(!restoringHistory)recordHistory();updateHistoryButtons()}
        options=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(4),dp(2),dp(4),dp(2))}
        val root=LinearLayout(context).apply{
            orientation=LinearLayout.VERTICAL;setBackgroundColor(palette.background)
            layoutParams=ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val stage=android.widget.FrameLayout(context).apply{
            setBackgroundColor(if(PandoraPalettes.key(context)=="vibe")0xff090909.toInt() else palette.background)
        }
        stage.addView(editor,android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT))
        val floating=LinearLayout(context).apply{
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            background=rounded(palette.surface,12,palette.line)
        }
        floatingTools=floating
        val compare=button("Comparar"){toggleCompare()};compareButton=compare
        floating.addView(compare,LinearLayout.LayoutParams(dp(86),dp(48)))
        floating.addView(iconButton(R.drawable.mv_fullscreen,"Redefinir zoom"){editor.resetView()},LinearLayout.LayoutParams(dp(48),dp(48)))
        val undo=iconButton(R.drawable.mv_restore,"Desfazer"){undo()};undoButton=undo
        floating.addView(undo,LinearLayout.LayoutParams(dp(48),dp(48)))
        val redo=iconButton(R.drawable.mv_forward,"Refazer"){redo()};redoButton=redo
        floating.addView(redo,LinearLayout.LayoutParams(dp(48),dp(48)))
        stage.addView(floating,android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.BOTTOM or Gravity.END
        ).apply{setMargins(dp(8),dp(8),dp(8),dp(8))})
        root.addView(stage,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
        val tools=listOf(
            EditorTool.TRANSFORM to "Modificar",EditorTool.FILTER to "Filtro",
            EditorTool.RESIZE to "Ajustar",EditorTool.FOCUS to "Foco",
            EditorTool.STICKER to "Adesivo",EditorTool.TEXT to "Texto",
            EditorTool.OVERLAY to "Sobreposição",EditorTool.DRAW to "Pincel"
        )
        val toolIcons=listOf(R.drawable.ed_modify,R.drawable.ed_filter,R.drawable.ed_adjust,R.drawable.ed_focus,R.drawable.ed_sticker,R.drawable.ed_text,R.drawable.ed_overlay,R.drawable.ed_brush)
        val toolRow=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),dp(2),dp(4),dp(2))}
        tools.forEachIndexed{index,tool->
            val(value,name)=tool
            val item=toolTile(name,toolIcons[index]){selectTool(value)}
            val available=(context.resources.displayMetrics.widthPixels/context.resources.displayMetrics.density).toInt()
            val tileWidth=(available/5).coerceIn(68,108)
            toolRow.addView(item,LinearLayout.LayoutParams(dp(tileWidth),dp(72)))
            toolButtons.add(value to item)
        }
        val toolPanel=HorizontalScrollView(context).apply{isFillViewport=true;isHorizontalScrollBarEnabled=false;addView(toolRow);setBackgroundColor(palette.surface)}
        toolScroll=toolPanel
        root.addView(toolPanel,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(76)))
        val optionsPanel=ScrollView(context).apply{isFillViewport=true;isVerticalScrollBarEnabled=true;addView(options);visibility=View.GONE}
        optionsScroll=optionsPanel
        root.addView(optionsPanel,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(168)))
        val bottom=LinearLayout(context).apply{
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),dp(2),dp(4),dp(2));setBackgroundColor(palette.card)
        }
        bottom.addView(iconButton(R.drawable.ed_close,"Cancelar"){if(tool!=EditorTool.NONE)closeTool(false)else requestClose()},LinearLayout.LayoutParams(dp(52),dp(48)))
        val title=text("EDITOR",14f).apply{typeface=Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER;setTextColor(palette.bright)};bottomTitle=title
        bottom.addView(title,LinearLayout.LayoutParams(0,dp(52),1f))
        val saveAction=button("Salvar",primary=true){if(tool!=EditorTool.NONE)closeTool(true)else showExportDialog()}
        bottomAction=saveAction;saveButtons.add(saveAction)
        bottom.addView(saveAction,LinearLayout.LayoutParams(dp(88),dp(48)))
        root.addView(bottom,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(58)))
        dialog=Dialog(context,palette.style).apply{
            requestWindowFeature(Window.FEATURE_NO_TITLE);setContentView(root);setCanceledOnTouchOutside(false)
            setOnDismissListener{
                overlayFiles.forEach{it.delete()};overlayFiles.clear()
                editor.release();original.recycle();dialog=null;onClosed?.invoke()
            }
            setOnKeyListener{_,keyCode,event->if(keyCode==KeyEvent.KEYCODE_BACK&&event.action==KeyEvent.ACTION_UP){requestClose();true}else false}
        }
        dialog?.show()
        dialog?.window?.apply{setBackgroundDrawable(ColorDrawable(palette.background));setDimAmount(0f);setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)}
        ViewCompat.setOnApplyWindowInsetsListener(root){view,insets->
            val bars=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom);insets
        }
        ViewCompat.requestApplyInsets(root)
        updateToolButtons();updateHistoryButtons()
    }

    private fun buildOutputPanel():LinearLayout{
        val selectedFormat=formatSpinner?.selectedItemPosition?:0
        val selectedQuality=(qualityBar?.progress?:94)+1
        val panel=card()
        panel.addView(section("Exportação"))
        val formatRow=row(text("Formato",13f))
        val format=spinner(listOf("PNG · sem perdas","JPEG · fundo branco"),selectedFormat){position->qualityPanel?.visibility=if(position==1)View.VISIBLE else View.GONE}
        formatSpinner=format;formatRow.addView(format,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))
        panel.addView(formatRow)
        qualityPanel=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;visibility=if(selectedFormat==1)View.VISIBLE else View.GONE}
        panel.addView(qualityPanel)
        val quality=SeekBar(context).apply{max=99;progress=selectedQuality-1;contentDescription="Qualidade JPEG";minimumHeight=dp(48);progressTintList=ColorStateList.valueOf(palette.accent);thumbTintList=ColorStateList.valueOf(palette.bright)}
        qualityBar=quality
        qualityPanel?.addView(text("Qualidade JPEG: $selectedQuality",13f))
        qualityPanel?.addView(quality)
        quality.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(seekBar:SeekBar){}
            override fun onProgressChanged(seekBar:SeekBar,progress:Int,fromUser:Boolean){qualityPanel?.getChildAt(0)?.let{(it as TextView).text="Qualidade JPEG: "+(progress+1)}}
            override fun onStopTrackingTouch(seekBar:SeekBar){}
        })
        panel.addView(mutedText("Prévia reduzida. O original permanece intacto; metadados compatíveis são preservados quando possível.",11f))
        return panel
    }

    private fun toolLabel(value:EditorTool)=when(value){
        EditorTool.TRANSFORM->"Modificar"
        EditorTool.FILTER->"Filtro"
        EditorTool.RESIZE->"Ajustar"
        EditorTool.FOCUS->"Foco"
        EditorTool.STICKER->"Adesivo"
        EditorTool.TEXT->"Texto"
        EditorTool.OVERLAY->"Sobreposição"
        EditorTool.DRAW->"Pincel"
        EditorTool.NONE->"Editor"
    }

    private fun selectTool(value:EditorTool){
        if(saving||value==tool||value==EditorTool.NONE)return
        if(tool!=EditorTool.NONE)closeTool(true)
        if(editor.showingOriginal)toggleCompare()
        tool=value;toolStartSpec=editor.spec;toolStartRatio=editor.cropRatio;toolHistorySnapshot=history.toList();toolHistoryIndexSnapshot=historyIndex
        editor.changeTool(when(value){
            EditorTool.TRANSFORM->PandoraImageEditorView.Tool.CROP
            EditorTool.DRAW->PandoraImageEditorView.Tool.DRAW
            else->PandoraImageEditorView.Tool.NONE
        })
        options.removeAllViews()
        when(value){
            EditorTool.TRANSFORM->showTransformOptions()
            EditorTool.FILTER->showFilterOptions()
            EditorTool.DRAW->showDrawOptions()
            EditorTool.RESIZE->showResizeOptions()
            EditorTool.FOCUS->showFocusOptions()
            EditorTool.TEXT->showTextOptions()
            EditorTool.STICKER->showStickerOptions()
            EditorTool.OVERLAY->showOverlayOptions()
            EditorTool.NONE->Unit
        }
        toolScroll?.visibility=View.GONE
        floatingTools?.visibility=View.GONE;editor.setPadding(dp(6),dp(6),dp(6),dp(6))
        optionsScroll?.layoutParams=LinearLayout.LayoutParams(-1,dp(if(value==EditorTool.TRANSFORM)154 else 184))
        optionsScroll?.visibility=View.VISIBLE;optionsScroll?.scrollTo(0,0)
        bottomTitle?.text=toolLabel(value).uppercase();bottomAction?.text="Aplicar"
        updateToolButtons()
    }

    private fun closeTool(apply:Boolean){
        if(tool==EditorTool.NONE)return
        if(!apply){
            history=toolHistorySnapshot.toMutableList();historyIndex=toolHistoryIndexSnapshot
            restoringHistory=true;editor.cropRatio=toolStartRatio;editor.spec=toolStartSpec;restoringHistory=false
        }
        tool=EditorTool.NONE;overlayStatus=null;editor.changeTool(PandoraImageEditorView.Tool.NONE);options.removeAllViews()
        optionsScroll?.visibility=View.GONE;toolScroll?.visibility=View.VISIBLE
        floatingTools?.visibility=View.VISIBLE;editor.setPadding(dp(6),dp(6),dp(6),dp(48))
        bottomTitle?.text="EDITOR";bottomAction?.text="Salvar"
        updateToolButtons();updateHistoryButtons()
    }

    private fun showExportDialog(){
        if(saving)return
        val export=AlertDialog.Builder(context,palette.style).setTitle("Exportar cópia").setView(buildOutputPanel())
            .setNegativeButton("Cancelar",null).setPositiveButton("Salvar"){_,_->saveCopy()}
        if(savedFile!=null)export.setNeutralButton("Compartilhar"){_,_->shareSaved()}
        export.show()
    }

    private fun updateToolButtons(){toolButtons.forEach{(value,button)->button.isSelected=value==tool;button.setTextColor(if(value==tool)palette.accent else palette.ink)}}
    private fun recordHistory(){
        val current=editor.spec
        if(historyIndex>=0&&history.getOrNull(historyIndex)==current){updateHistoryButtons();return}
        while(history.size>historyIndex+1)history.removeAt(history.lastIndex)
        history.add(current);if(history.size>40)history.removeAt(0);historyIndex=history.lastIndex;updateHistoryButtons()
    }
    private fun updateHistoryButtons(){
        undoButton?.let{it.isEnabled=historyIndex>0;it.alpha=if(it.isEnabled)1f else .4f}
        redoButton?.let{it.isEnabled=historyIndex<history.lastIndex;it.alpha=if(it.isEnabled)1f else .4f}
    }
    private fun restoreHistory(index:Int){
        if(index !in history.indices)return
        restoringHistory=true;historyIndex=index;editor.spec=history[index];restoringHistory=false;updateHistoryButtons()
    }
    private fun undo(){if(historyIndex>0)restoreHistory(historyIndex-1)}
    private fun redo(){if(historyIndex<history.lastIndex)restoreHistory(historyIndex+1)}
    private fun hasUnsavedChanges()=if(savedSpec==null)editor.spec!=initialSpec else editor.spec!=savedSpec
    private fun toggleCompare(){
        editor.showingOriginal=!editor.showingOriginal
        compareButton?.let{it.text=if(editor.showingOriginal)"Editada"else "Comparar";styleButton(it,selected=editor.showingOriginal)}
    }
    private fun requestClose(){
        if(saving){Toast.makeText(context,"Aguarde a cópia ser salva.",Toast.LENGTH_SHORT).show();return}
        if(tool!=EditorTool.NONE){closeTool(false);return}
        if(editor.showingOriginal){toggleCompare();return}
        if(!hasUnsavedChanges()){dialog?.dismiss();return}
        AlertDialog.Builder(context,palette.style).setTitle("Descartar alterações?")
            .setMessage("A edição ainda não foi salva como cópia.")
            .setNegativeButton("Continuar editando",null)
            .setNeutralButton("Descartar"){_,_->dialog?.dismiss()}
            .setPositiveButton("Salvar cópia"){_,_->closeAfterSave=true;saveCopy()}.show()
    }

    private fun showTransformOptions(){
        // Compact dedicated crop deck: mirror, fine rotation, quarter-turn and
        // a horizontal row of aspect choices. The image remains the main area.
        val transform=row()
        transform.addView(iconButton(R.drawable.ed_mirror,"Espelhar horizontal"){editor.flip(true)},LinearLayout.LayoutParams(dp(48),dp(46)))
        val angle=text("%.0f°".format(editor.spec.straighten.toFloat()),13f).apply{gravity=Gravity.CENTER}
        val fine=SeekBar(context).apply{
            max=90;progress=editor.spec.straighten+45;contentDescription="Rotação fina";progressTintList=ColorStateList.valueOf(palette.accent);thumbTintList=ColorStateList.valueOf(palette.bright)
        }
        fine.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(seekBar:SeekBar){}
            override fun onProgressChanged(seekBar:SeekBar,progress:Int,fromUser:Boolean){angle.text=(progress-45).toString()+"°"}
            override fun onStopTrackingTouch(seekBar:SeekBar){editor.straighten(seekBar.progress-45)}
        })
        transform.addView(fine,LinearLayout.LayoutParams(0,dp(46),1f));transform.addView(angle,LinearLayout.LayoutParams(dp(42),dp(46)))
        transform.addView(iconButton(R.drawable.mv_rotate,"Girar 90 graus"){editor.rotate(90)},LinearLayout.LayoutParams(dp(48),dp(46)))
        options.addView(transform)
        val values=listOf<Double?>(null,1.0,16.0/9,4.0/3,9.0/16,3.0/2,2.0/3,16.0/10)
        val names=listOf("Livre","1:1","16:9","4:3","9:16","3:2","2:3","16:10")
        val icons=listOf(R.drawable.ed_crop_free,R.drawable.ed_crop_square,R.drawable.ed_crop_wide,R.drawable.ed_crop_wide,R.drawable.ed_crop_tall,R.drawable.ed_crop_wide,R.drawable.ed_crop_tall,R.drawable.ed_crop_wide)
        val presets=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        val tiles=mutableListOf<Button>()
        fun mark(){
            tiles.forEachIndexed{i,b->val active=i==ratioChoice;b.isSelected=active
                b.setTextColor(if(active)palette.accent else palette.ink)
                b.background=RippleDrawable(ColorStateList.valueOf(0x33c6a45e),rounded(if(active)palette.card else palette.surface,8,if(active)palette.accent else null),null)}
        }
        presets.addView(toolTile("Redefinir",R.drawable.mv_restore){
            editor.resetTransform();editor.cropRatio=null;editor.spec=editor.spec.copy(crop=null);changed()
            ratioChoice=0;fine.progress=45;mark()
        },LinearLayout.LayoutParams(dp(76),dp(76)))
        values.forEachIndexed{index,value->
            val tile=toolTile(names[index],icons[index]){ratioChoice=index;editor.applyCropRatio(value);mark()}
            tiles.add(tile);presets.addView(tile,LinearLayout.LayoutParams(dp(72),dp(76)))
        }
        presets.addView(toolTile("Personalizar",R.drawable.ed_crop_free){showCustomRatio{ratioChoice=values.size;mark()}},LinearLayout.LayoutParams(dp(92),dp(76)))
        presets.addView(toolTile("Vertical",R.drawable.ed_mirror){editor.flip(false)},LinearLayout.LayoutParams(dp(76),dp(76)))
        presets.addView(toolTile("Centralizar",R.drawable.ed_crop_square){editor.centerCrop()},LinearLayout.LayoutParams(dp(88),dp(76)))
        ratioChoice=values.indexOf(editor.cropRatio).coerceAtLeast(0)
        mark()
        options.addView(HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=false;addView(presets)},LinearLayout.LayoutParams(-1,dp(82)))
    }

    private fun showCustomRatio(onApplied:()->Unit={}){
        val width=numberEdit(16);val height=numberEdit(9)
        width.hint="Largura";height.hint="Altura"
        val panel=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;setPadding(dp(16),dp(8),dp(16),dp(8))}
        panel.addView(width,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f));panel.addView(height,LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))
        AlertDialog.Builder(context,palette.style).setTitle("Proporção personalizada").setView(panel).setNegativeButton("Cancelar",null).setPositiveButton("Aplicar"){_,_->
            val w=width.text.toString().toDoubleOrNull();val h=height.text.toString().toDoubleOrNull()
            if(w!=null&&h!=null&&w.isFinite()&&h.isFinite()&&w>0&&h>0){editor.applyCropRatio(w/h);onApplied()}else Toast.makeText(context,"Informe dois números maiores que zero.",Toast.LENGTH_SHORT).show()
        }.show()
    }

    private fun showFilterOptions(){
        val filters=listOf("none","gray","sepia","cold","warm","soft","contrast")
        val labels=listOf("Original","Preto e branco","Sépia","Frio","Quente","Suave","Contraste")
        val selected=filters.indexOf(editor.spec.filter).coerceAtLeast(0)
        options.addView(section("Filtro"))
        options.addView(spinner(labels,selected){index->editor.spec=editor.spec.copy(filter=filters[index]);changed()})
        options.addView(button("Redefinir filtro"){editor.spec=editor.spec.copy(filter="none");changed()})
        options.addView(mutedText("Os ajustes de brilho, contraste e saturação ficam em Ajustar.",13f))
    }

    private fun showDrawOptions(){
        options.addView(section("Desenho"))
        options.addView(mutedText("Toque e arraste sobre a imagem para desenhar.",13f))
        options.addView(button("Escolher cor"){
            val colors=listOf(Color.BLACK,Color.WHITE,0xffff5555.toInt(),0xff55ff55.toInt(),0xff5555ff.toInt(),0xffffcc00.toInt(),0xffff00ff.toInt(),0xff00ffff.toInt())
            val names=listOf("Preto","Branco","Vermelho","Verde","Azul","Amarelo","Magenta","Ciano")
            AlertDialog.Builder(context,palette.style).setTitle("Cor do desenho").setSingleChoiceItems(names.toTypedArray(),0){picker,which->
                editor.changeDrawColor(colors[which]);picker.dismiss()
            }.show()
        })
        val brush=card();slider(brush,"Espessura",1,100,(editor.drawWidth*1000).roundToInt().coerceIn(1,100)){editor.changeDrawWidth(it/1000f)};options.addView(brush)
        addButtonRow(button("Desfazer traço"){
            if(editor.spec.strokes.isNotEmpty()){editor.spec=editor.spec.copy(strokes=editor.spec.strokes.dropLast(1));changed()}
        },button("Limpar desenho") {
            if(editor.spec.strokes.isNotEmpty()){editor.spec=editor.spec.copy(strokes=emptyList());changed()}
        })
    }

    private fun colorPicker(title:String,current:Int,onPick:(Int)->Unit){
        val colors=listOf(Color.BLACK,Color.WHITE,0xffff5555.toInt(),0xff55ff55.toInt(),0xff5555ff.toInt(),0xffffcc00.toInt(),0xffff00ff.toInt(),0xff00ffff.toInt(),0xffc6a45e.toInt())
        val names=listOf("Preto","Branco","Vermelho","Verde","Azul","Amarelo","Magenta","Ciano","Dourado")
        AlertDialog.Builder(context,palette.style).setTitle(title).setSingleChoiceItems(names.toTypedArray(),colors.indexOf(current).coerceAtLeast(0)){picker,which->
            onPick(colors[which]);picker.dismiss()
        }.show()
    }
    private fun showFocusOptions(){
        options.addView(section("Foco"))
        val panel=card()
        slider(panel,"Intensidade",0,100,editor.spec.focus){editor.spec=editor.spec.copy(focus=it);changed()}
        options.addView(panel)
        options.addView(mutedText("A vinheta escurece as bordas e mantém o centro evidente na prévia e na cópia.",12f))
    }
    private fun showTextOptions(){
        options.addView(section("Texto"))
        var color=editor.spec.text?.color?:Color.WHITE
        var size=editor.spec.text?.size?:0.08f
        var x=editor.spec.text?.x?:0.5f
        var y=editor.spec.text?.y?:0.5f
        val input=EditText(context).apply{
            inputType=InputType.TYPE_CLASS_TEXT;maxLines=1;hint="Texto da imagem"
            setText(editor.spec.text?.value.orEmpty());setSelection(text.length)
            setTextColor(palette.ink);setHintTextColor(palette.muted);minimumHeight=dp(48)
            setPadding(dp(8),0,dp(8),0);background=rounded(palette.card,8,palette.line)
        }
        fun update(){
            val value=input.text.toString()
            editor.spec=editor.spec.copy(text=if(value.isBlank())null else PandoraEditText(value,color,size,x,y))
            changed()
        }
        input.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){}
            override fun afterTextChanged(s:Editable?){update()}
        })
        options.addView(input)
        options.addView(button("Cor do texto"){colorPicker("Cor do texto",color){color=it;update()}})
        val appearance=card()
        slider(appearance,"Tamanho",1,50,(size*100).roundToInt().coerceIn(1,50)){size=it/100f;update()}
        options.addView(appearance)
        val position=card()
        slider(position,"Horizontal",0,100,(x*100).roundToInt()){x=it/100f;update()}
        slider(position,"Vertical",0,100,(y*100).roundToInt()){y=it/100f;update()}
        options.addView(position)
        addButtonRow(button("Limpar texto"){input.text.clear()})
        options.addView(mutedText("O texto aparece na prévia e é desenhado na cópia exportada.",12f))
    }
    private fun showStickerOptions(){
        val initial=editor.spec.sticker?:PandoraEditSticker().also{editor.spec=editor.spec.copy(sticker=it);changed()}
        var kind=initial.kind
        var color=initial.color
        var x=initial.x
        var y=initial.y
        var scale=initial.scale
        fun update(){editor.spec=editor.spec.copy(sticker=PandoraEditSticker(kind,color,x,y,scale));changed()}
        options.addView(section("Adesivo"))
        val kinds=listOf("circle","star","heart")
        val labels=listOf("Círculo","Estrela","Coração")
        options.addView(spinner(labels,kinds.indexOf(kind).coerceAtLeast(0)){kind=kinds[it];update()})
        options.addView(button("Cor do adesivo"){colorPicker("Cor do adesivo",color){color=it;update()}})
        val appearance=card()
        slider(appearance,"Tamanho",2,100,(scale*100).roundToInt().coerceIn(2,100)){scale=it/100f;update()}
        options.addView(appearance)
        val position=card()
        slider(position,"Horizontal",0,100,(x*100).roundToInt()){x=it/100f;update()}
        slider(position,"Vertical",0,100,(y*100).roundToInt()){y=it/100f;update()}
        options.addView(position)
        addButtonRow(button("Remover adesivo"){editor.spec=editor.spec.copy(sticker=null);changed()})
        options.addView(mutedText("Formas vetoriais são renderizadas na prévia e na cópia, sem depender de imagem externa.",12f))
    }

    fun setOverlay(file:File):Boolean{
        if(!file.isFile)return false
        if(overlayFiles.none{it.absolutePath==file.absolutePath}&&overlayFiles.size>=4){
            val reusable=overlayFiles.firstOrNull{candidate->history.none{it.overlay?.path==candidate.absolutePath}&&editor.spec.overlay?.path!=candidate.absolutePath}
            if(reusable==null)return false
            reusable.delete();overlayFiles.remove(reusable)
        }
        val current=editor.spec.overlay
        overlayFiles.add(file)
        editor.spec=editor.spec.copy(overlay=PandoraEditOverlay(file.absolutePath,current?.x?:0.5f,current?.y?:0.5f,current?.scale?:0.25f,current?.opacity?:100))
        overlayStatus?.text=file.name;changed();return true
    }
    fun isShowing()=dialog?.isShowing==true
    private fun showOverlayOptions(){
        options.addView(section("Sobreposição"))
        val current=editor.spec.overlay
        overlayStatus=mutedText(current?.let{File(it.path).name}?:"Nenhuma imagem selecionada",12f)
        overlayStatus?.let{options.addView(it)}
        options.addView(button(if(current==null)"Escolher imagem"else"Escolher outra imagem"){
            overlayPicker?.invoke()?:Toast.makeText(context,"Seletor de arquivos indisponível.",Toast.LENGTH_SHORT).show()
        })
        fun update(block:(PandoraEditOverlay)->PandoraEditOverlay){
            val value=editor.spec.overlay?:return
            editor.spec=editor.spec.copy(overlay=block(value));changed()
        }
        val panel=card()
        slider(panel,"Horizontal",0,100,((current?.x?:0.5f)*100).roundToInt()){value->update{overlay->overlay.copy(x=value/100f)}}
        slider(panel,"Vertical",0,100,((current?.y?:0.5f)*100).roundToInt()){value->update{overlay->overlay.copy(y=value/100f)}}
        slider(panel,"Tamanho",2,100,((current?.scale?:0.25f)*100).roundToInt().coerceIn(2,100)){value->update{overlay->overlay.copy(scale=value/100f)}}
        slider(panel,"Opacidade",0,100,current?.opacity?:100){value->update{overlay->overlay.copy(opacity=value)}}
        options.addView(panel)
        addButtonRow(button("Remover sobreposição"){editor.spec=editor.spec.copy(overlay=null);overlayStatus?.text="Nenhuma imagem selecionada";changed()})
        options.addView(mutedText("A imagem escolhida é copiada privadamente e limitada em memória; o original permanece intacto.",12f))
    }

    private fun baseSize():Pair<Int,Int>{
        val spec=editor.spec.copy(resizeWidth=null,resizeHeight=null)
        val width=sourceSize?.width?:original.width
        val height=sourceSize?.height?:original.height
        return PandoraImageEditorEngine.outputSize(width,height,spec)
    }
    private fun showResizeOptions(){
        options.addView(section("Ajustes de cor"))
        val adjustments=card()
        slider(adjustments,"Brilho",-100,100,editor.spec.brightness){editor.spec=editor.spec.copy(brightness=it)}
        slider(adjustments,"Contraste",-100,100,editor.spec.contrast){editor.spec=editor.spec.copy(contrast=it)}
        slider(adjustments,"Saturação",0,200,editor.spec.saturation){editor.spec=editor.spec.copy(saturation=it)}
        options.addView(adjustments)
        options.addView(button("Redefinir ajustes"){editor.spec=editor.spec.copy(brightness=0,contrast=0,saturation=100);changed()})
        val base=baseSize()
        val width=numberEdit(editor.spec.resizeWidth?:base.first)
        val height=numberEdit(editor.spec.resizeHeight?:base.second)
        width.hint="Largura";height.hint="Altura"
        val keep=CheckBox(context).apply{text="Manter proporção";isChecked=editor.spec.keepAspectRatio;setTextColor(palette.ink);minimumHeight=dp(48)}
        var updating=false
        fun updatedWidth(value:Int?):Int?{
            if(!keep.isChecked||value==null)return value
            val current=baseSize();return maxOf(1,(value.toDouble()*current.second/current.first).roundToInt())
        }
        fun updatedHeight(value:Int?):Int?{
            if(!keep.isChecked||value==null)return value
            val current=baseSize();return maxOf(1,(value.toDouble()*current.first/current.second).roundToInt())
        }
        fun setFields(newWidth:Int?,newHeight:Int?){
            updating=true;newWidth?.let{width.setText(it.toString())};newHeight?.let{height.setText(it.toString())};updating=false
        }
        fun watchWidth(){
            if(updating)return
            val value=width.text.toString().toIntOrNull();val calculated=updatedWidth(value)
            editor.spec=editor.spec.copy(resizeWidth=value,resizeHeight=if(keep.isChecked)calculated else height.text.toString().toIntOrNull());changed()
            if(keep.isChecked&&calculated!=null)setFields(null,calculated)
        }
        fun watchHeight(){
            if(updating)return
            val value=height.text.toString().toIntOrNull();val calculated=updatedHeight(value)
            editor.spec=editor.spec.copy(resizeWidth=if(keep.isChecked)calculated else width.text.toString().toIntOrNull(),resizeHeight=value);changed()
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
        keep.setOnCheckedChangeListener{_,checked->editor.spec=editor.spec.copy(keepAspectRatio=checked);changed();if(checked)watchWidth()}
        options.addView(section("Dimensões da cópia"));options.addView(row(width,height));options.addView(keep)
        options.addView(mutedText("A prévia segue a proporção; a exportação respeita o limite de memória do aparelho.",13f))
    }

    private fun buildRequest(spec:PandoraImageEditSpec):JSONObject{
        val request=JSONObject().put("paths",JSONArray().put(JSONArray(pathJson))).put("mode","composed")
            .put("rotation",spec.rotation).put("straighten",spec.straighten).put("flipHorizontal",spec.flipHorizontal).put("flipVertical",spec.flipVertical)
            .put("filter",spec.filter).put("brightness",spec.brightness).put("contrast",spec.contrast).put("saturation",spec.saturation)
            .put("keepAspectRatio",spec.keepAspectRatio).put("focus",spec.focus)
        spec.crop?.let{crop->request.put("crop",JSONObject().put("left",crop.left).put("top",crop.top).put("right",crop.right).put("bottom",crop.bottom))}
        spec.resizeWidth?.let{request.put("resizeWidth",it)};spec.resizeHeight?.let{request.put("resizeHeight",it)}
        val strokes=JSONArray()
        for(stroke in spec.strokes){
            val points=JSONArray()
            for(point in stroke.points)points.put(JSONArray().put(point.x).put(point.y))
            strokes.put(JSONObject().put("color",stroke.color).put("width",stroke.width).put("points",points))
        }
        request.put("strokes",strokes)
        spec.text?.let{text->request.put("text",JSONObject().put("value",text.value).put("color",text.color)
            .put("size",text.size).put("x",text.x).put("y",text.y))}
        spec.sticker?.let{sticker->request.put("sticker",JSONObject().put("kind",sticker.kind).put("color",sticker.color)
            .put("x",sticker.x).put("y",sticker.y).put("scale",sticker.scale))}
        spec.overlay?.let{overlay->request.put("overlay",JSONObject().put("path",overlay.path).put("x",overlay.x)
            .put("y",overlay.y).put("scale",overlay.scale).put("opacity",overlay.opacity))}
        val format=formatSpinner?.selectedItemPosition?:0
        request.put("ext",if(format==1)"jpg"else "png").put("quality",(qualityBar?.progress?:94)+1)
        return request
    }

    private fun setSaving(enabled:Boolean){saveButtons.forEach{it.isEnabled=enabled;it.alpha=if(enabled)1f else .4f}}
    private fun saveCopy(){
        if(saving)return
        if(source.length()!=size||source.lastModified()!=modified){Toast.makeText(context,"A imagem mudou. Abra o editor novamente.",Toast.LENGTH_SHORT).show();return}
        saving=true;setSaving(false);shareButton?.isEnabled=false;shareButton?.alpha=.4f
        val requestSpec=editor.spec
        save(buildRequest(requestSpec)){file->
            saving=false;savedFile=file;savedSpec=if(file!=null)requestSpec else savedSpec;setSaving(true)
            shareButton?.isEnabled=file!=null;shareButton?.alpha=if(file!=null)1f else .4f
            if(closeAfterSave){closeAfterSave=false;if(file!=null)dialog?.dismiss()}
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
