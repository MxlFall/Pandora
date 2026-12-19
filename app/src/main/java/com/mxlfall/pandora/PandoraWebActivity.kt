package com.mxlfall.pandora

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Rational
import android.content.pm.ApplicationInfo
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.app.AlertDialog
import android.net.Uri
import android.webkit.ValueCallback
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Color
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.ComponentActivity
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import org.json.JSONObject

/**
 * Hatchable's exact offline layout inside Android. The UI is local, and storage
 * operations travel through PandoraNativeBridge, never through a remote server.
 */
class PandoraWebActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var bridge: PandoraNativeBridge
    private var externalArchiveFile:java.io.File?=null
    private var externalArchivePath:org.json.JSONArray?=null
    internal fun closeExternalArchive(){if(externalArchiveFile!=null)finish()}
    private var permissionDialogOpen = false
    private var storageGranted = false
    @Volatile internal var returningFromInternalViewer = false
    @Volatile internal var mediaViewerChanged = false
    @Volatile internal var mediaViewerAction: String? = null
    private val requestLegacy = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { updateStoragePermission() }
    private val requestManager = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { updateStoragePermission() }

    private fun hasStorageAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    private fun updateStoragePermission() {
        val granted = hasStorageAccess()
        val accessChanged=granted!=storageGranted
        storageGranted=granted
        if(accessChanged){
            bridge.invalidateStorageRoots()
            // The old page may still contain cached files from revoked storage.
            // Reinitialise the adapter on either permission transition.
            if(::webView.isInitialized&&!isFinishing&&!isDestroyed)webView.reload()
        }
        if (!granted && !permissionDialogOpen && externalArchiveFile==null) {
            permissionDialogOpen = true
            AlertDialog.Builder(this)
                .setTitle("Acesso aos arquivos")
                .setMessage("Para mostrar os arquivos reais do celular, o Pandora precisa de acesso ao armazenamento. A interface funciona offline.")
                .setPositiveButton("Permitir") { _, _ ->
                    permissionDialogOpen = false
                    if (Build.VERSION.SDK_INT >= 30) {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + packageName)
                        )
                        try { requestManager.launch(intent) }
                        catch (_: Exception) {
                            requestManager.launch(
                                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                            )
                        }
                    } else {
                        requestLegacy.launch(arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        ))
                    }
                }
                .setNegativeButton("Agora não") { _, _ ->
                    permissionDialogOpen = false
                }
                .show()
        }
    }
    private var safRoot:java.io.File?=null
    private var safTarget:java.io.File?=null
    private var safDialogOpen=false
    private val safPicker=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
        val root=safRoot;val target=safTarget
        safRoot=null;safTarget=null;safDialogOpen=false
        val uri=result.data?.data
        if(result.resultCode!=RESULT_OK||uri==null||root==null||target==null){
            safResult(false,"Autorização cancelada. Nenhum arquivo foi alterado.")
        }else{
            val outcome=runCatching{
                require(uri.authority==PandoraSafPaths.AUTHORITY&&android.provider.DocumentsContract.isTreeUri(uri)){
                    "Selecione uma pasta do cartão SD, não um provedor de nuvem."
                }
                val scope=PandoraSafPaths.scope(root,android.provider.DocumentsContract.getTreeDocumentId(uri))
                    ?:error("Selecione o cartão SD correto.")
                require(PandoraSafPaths.covers(scope,target)){"Selecione a pasta solicitada ou uma pasta superior do mesmo cartão."}
                val allowed=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                val flags=(result.data?.flags?:0) and allowed
                require(flags==allowed){"O Android não concedeu acesso de leitura e escrita."}
                contentResolver.takePersistableUriPermission(uri,flags)
                require(contentResolver.persistedUriPermissions.any{it.uri==uri&&it.isReadPermission&&it.isWritePermission}){
                    "Não foi possível guardar a autorização."
                }
            }
            safResult(outcome.isSuccess,if(outcome.isSuccess)"Acesso ao cartão SD autorizado. Repita a operação."else outcome.exceptionOrNull()?.message?:"Não foi possível autorizar.")
        }
    }
    private fun safResult(ok:Boolean,message:String){
        if(::webView.isInitialized)webView.evaluateJavascript(
            "window.PandoraSafResult && window.PandoraSafResult("+ok+","+JSONObject.quote(message)+")",null)
        else android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_LONG).show()
    }
    internal fun requestSafTree(root:java.io.File,folder:java.io.File){
        if(safDialogOpen||isFinishing||isDestroyed)return
        safDialogOpen=true
        AlertDialog.Builder(this)
            .setTitle("Acesso ao cartão SD")
            .setMessage("Para criar, renomear, copiar, mover ou apagar nesta pasta, autorize a escrita no seletor do Android. Escolha a pasta desejada ou uma pasta superior no mesmo cartão. No Android 10, você pode escolher a raiz do cartão. Em versões que bloqueiam a raiz, autorize a subpasta desejada. A autorização será lembrada.")
            .setPositiveButton("Conceder acesso"){_,_->
                safRoot=root;safTarget=folder
                try{
                    val relative=folder.canonicalFile.relativeTo(root.canonicalFile).path.replace(java.io.File.separatorChar,'/')
                    val initial=android.provider.DocumentsContract.buildDocumentUri(PandoraSafPaths.AUTHORITY,root.name+":"+relative)
                    safPicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply{
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                        putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,initial)
                    })
                }catch(e:Exception){safRoot=null;safTarget=null;safDialogOpen=false;safResult(false,"Não foi possível abrir o seletor de pastas.")}
            }.setNegativeButton("Cancelar"){_,_->safDialogOpen=false;safResult(false,"Autorização cancelada. Repita a operação quando desejar.")}
            .setOnCancelListener{safDialogOpen=false;safResult(false,"Autorização cancelada.")}.show()
    }

    override fun onSaveInstanceState(outState:Bundle){
        super.onSaveInstanceState(outState)
        outState.putString("safRoot",safRoot?.absolutePath)
        outState.putString("safTarget",safTarget?.absolutePath)
    }

    private var chosenFiles: ValueCallback<Array<Uri>>? = null
    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        chosenFiles?.onReceiveValue(
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        )
        chosenFiles = null
    }

    private var themedLaunchCover: android.widget.ImageView? = null
    private fun dismissLaunchCover(){
        val cover=themedLaunchCover?:return
        (cover.parent as? android.view.ViewGroup)?.removeView(cover)
        themedLaunchCover=null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        safRoot=savedInstanceState?.getString("safRoot")?.let{java.io.File(it)}
        safTarget=savedInstanceState?.getString("safTarget")?.let{java.io.File(it)}
        safDialogOpen=safTarget!=null
        applyAppearance()
        if(intent.hasExtra(PandoraExternalArchiveLaunch.EXTRA)){
            val file=PandoraExternalArchiveLaunch.take(intent.getStringExtra(PandoraExternalArchiveLaunch.EXTRA).orEmpty())
            if(file==null){android.widget.Toast.makeText(this,"Abra o compactado novamente.",android.widget.Toast.LENGTH_LONG).show();finish();return}
            externalArchiveFile=file
        }
        bridge = PandoraNativeBridge(this)
        externalArchiveFile?.let{file->
            try{externalArchivePath=bridge.mountExternalArchive(file)}
            catch(e:Exception){android.widget.Toast.makeText(this,e.message?:"Compactado indisponível.",android.widget.Toast.LENGTH_LONG).show();finish();return}
        }

        val allowedAssets = setOf(
            "index.html", "style.css", "app.js", "formats.js",
            "image-viewer.js", "android-adapter.js", "manifest.webmanifest"
        )
        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/pandora/", WebViewAssetLoader.PathHandler { path ->
                if (path !in allowedAssets) null
                else try {
                    val mime = when {
                        path.endsWith(".html") -> "text/html"
                        path.endsWith(".css") -> "text/css"
                        path.endsWith(".webmanifest") -> "application/manifest+json"
                        else -> "text/javascript"
                    }
                    WebResourceResponse(mime, "utf-8", assets.open("pandora/$path"))
                } catch (_: Exception) { null }
            })
            .addPathHandler("/thumb/", WebViewAssetLoader.PathHandler { key ->
                if (!key.matches(Regex("[a-f0-9-]{36}"))) null
                else bridge.thumbnailResponse(key)
            })
            .addPathHandler("/appicon/", WebViewAssetLoader.PathHandler { key ->
                if (!key.matches(Regex("[a-f0-9-]{36}"))) null else bridge.appIconResponse(key)
            })
            .addPathHandler("/media/", WebViewAssetLoader.PathHandler { key ->
                if (!key.matches(Regex("[a-f0-9-]{36}"))) null
                else bridge.mediaResponse(key)
            })
            .build()

        webView = WebView(this).apply {
            setBackgroundColor(PandoraPalettes.get(this@PandoraWebActivity).background)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // Only bundled local media is allowed by the origin policy below.
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                // Only files explicitly selected with the system picker are exposed.
                allowContentAccess = true
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            isVerticalScrollBarEnabled = false
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: WebChromeClient.FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    chosenFiles?.onReceiveValue(null)
                    chosenFiles = filePathCallback
                    try {
                        val picker = fileChooserParams?.createIntent()
                            ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                type = "*/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                            }
                        filePicker.launch(picker)
                    } catch (_: Exception) {
                        chosenFiles?.onReceiveValue(null)
                        chosenFiles = null
                    }
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageCommitVisible(view:WebView?,url:String?) {
                    super.onPageCommitVisible(view,url)
                    dismissLaunchCover()
                }
                override fun onPageFinished(view:WebView?,url:String?) {
                    super.onPageFinished(view,url)
                    dismissLaunchCover()
                    val file=externalArchiveFile;val path=externalArchivePath
                    if(file!=null&&path!=null&&url==PandoraNativeBridge.ORIGIN+"/pandora/index.html"){
                        view?.evaluateJavascript("window.PandoraOpenGrantedArchive && window.PandoraOpenGrantedArchive("+path.toString()+","+JSONObject.quote(file.name)+")",null)
                    }
                }
                private fun forbidden() =
                    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

                override fun shouldOverrideUrlLoading(
                    view: WebView?, request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return true
                    // Navigation is restricted to local bundled HTML; never open
                    // external content in a context exposing the native bridge.
                    return uri.scheme != "https" ||
                        uri.host != "appassets.androidplatform.net" ||
                        uri.path != "/pandora/index.html"
                }

                override fun shouldInterceptRequest(
                    view: WebView?, request: WebResourceRequest?
                ): WebResourceResponse? {
                    val uri = request?.url ?: return forbidden()
                    if (uri.scheme != "https" || uri.host != "appassets.androidplatform.net") {
                        return forbidden()
                    }
                    if (uri.path?.startsWith("/media/") == true) {
                        val key = uri.lastPathSegment.orEmpty()
                        return if (key.matches(Regex("[a-f0-9-]{36}")))
                            bridge.mediaResponse(key, request?.requestHeaders
                                ?.entries?.firstOrNull { it.key.equals("Range", ignoreCase = true) }
                                ?.value)
                                ?: forbidden()
                        else forbidden()
                    }
                    return assetLoader.shouldInterceptRequest(uri) ?: forbidden()
                }
            }
            addJavascriptInterface(bridge, "PandoraAndroid")
            loadUrl(PandoraNativeBridge.ORIGIN + "/pandora/index.html")
        }
        bridge.setResponder { id, response ->
            if (::webView.isInitialized&&!isFinishing&&!isDestroyed) {
                webView.evaluateJavascript(
                    "window.PandoraNativeResult && window.PandoraNativeResult(" +
                        JSONObject.quote(id) + "," + JSONObject.quote(response) + ")", null
                )
            }
        }
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
        setContentView(FrameLayout(this).apply {
            addView(webView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            val cover=android.widget.ImageView(this@PandoraWebActivity).apply{
                val palette=PandoraPalettes.get(this@PandoraWebActivity)
                setBackgroundColor(palette.background)
                setImageResource(R.drawable.pandora_brand)
                setColorFilter(palette.accent)
                scaleType=android.widget.ImageView.ScaleType.CENTER_INSIDE
                val pad=(48*resources.displayMetrics.density).toInt()
                setPadding(pad,pad,pad,pad)
                contentDescription="Pandora"
                isClickable=true
            }
            themedLaunchCover=cover
            addView(cover,FrameLayout.LayoutParams(-1,-1))
            cover.postDelayed({dismissLaunchCover()},5000L)
        })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    "typeof pandoraAndroidBack === 'function' ? pandoraAndroidBack() : false"
                ) { handled ->
                    if (handled != "true") finish()
                }
            }
        })
    }

    internal fun rotateVideoScreen() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    internal fun resetVideoScreen() {
        if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    internal fun enterVideoPip(width: Int, height: Int) {
        val success = runCatching {
            if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) false
            else {
                val ratio = if (width > 0 && height > 0) (width.toDouble() / height).coerceIn(1.0 / 2.39, 2.39) else 16.0 / 9.0
                enterPictureInPictureMode(PictureInPictureParams.Builder()
                    .setAspectRatio(Rational((ratio * 10000).toInt(), 10000)).build())
            }
        }.getOrDefault(false)
        if (!success && ::webView.isInitialized)
            webView.evaluateJavascript("window.PandoraVideoPipFailed && window.PandoraVideoPipFailed()", null)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (::webView.isInitialized) webView.evaluateJavascript(
            "window.PandoraVideoPipChanged && window.PandoraVideoPipChanged(" + isInPictureInPictureMode + ")", null)
    }

    internal fun applyAppearance(){
        val palette=PandoraPalettes.get(this);val light=PandoraPalettes.key(this)=="light"
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(palette.background))
        window.statusBarColor=palette.background;window.navigationBarColor=palette.background
        val controller=androidx.core.view.WindowInsetsControllerCompat(window,window.decorView)
        controller.isAppearanceLightStatusBars=light;controller.isAppearanceLightNavigationBars=light
        if(::webView.isInitialized)webView.setBackgroundColor(palette.background)
        themedLaunchCover?.apply{setBackgroundColor(palette.background);setColorFilter(palette.accent)}
    }
    override fun onConfigurationChanged(newConfig:Configuration){
        super.onConfigurationChanged(newConfig);applyAppearance()
        if(::webView.isInitialized)webView.evaluateJavascript("window.PandoraSystemThemeChanged && window.PandoraSystemThemeChanged()",null)
    }
    override fun onResume() {
        super.onResume();applyAppearance()
        if(::webView.isInitialized)webView.evaluateJavascript("window.PandoraSystemThemeChanged && window.PandoraSystemThemeChanged()",null)
        if (::webView.isInitialized) {
            if (hasStorageAccess() != storageGranted) updateStoragePermission()
            else if (storageGranted) {
                val docChanges=getSharedPreferences("pandora.document.changes",MODE_PRIVATE)
                val changed = mediaViewerChanged||docChanges.getBoolean("changed",false)
                if(changed)docChanges.edit().remove("changed").apply()
                mediaViewerChanged = false
                val action = mediaViewerAction
                mediaViewerAction = null
                if(returningFromInternalViewer)webView.evaluateJavascript("typeof window.PandoraResumeReading === 'function' && window.PandoraResumeReading()",null)
                val internalViewer=returningFromInternalViewer
                returningFromInternalViewer=false
                val refresh = if(internalViewer&&!changed) "null" else "typeof pandoraAndroidRefresh === 'function' && !videoViewerState ? pandoraAndroidRefresh(" + changed + ") : null"
                val callback = if (action == null) refresh else refresh +
                    ";window.PandoraViewerReturn && window.PandoraViewerReturn(" + JSONObject.quote(action) + ")"
                if(callback!="null")webView.post{if(!isFinishing&&!isDestroyed)webView.evaluateJavascript(callback,null)}
            }
            if (!storageGranted && !permissionDialogOpen && externalArchiveFile==null) updateStoragePermission()
        }
    }

    override fun onTrimMemory(level:Int) {
        super.onTrimMemory(level)
        if(::bridge.isInitialized)bridge.trimThumbnailMemory(level)
    }

    override fun onDestroy() {
        chosenFiles?.onReceiveValue(null)
        chosenFiles = null
        if(::bridge.isInitialized)bridge.close()
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("PandoraAndroid")
            webView.stopLoading()
            webView.destroy()
        }
        externalArchiveFile?.let{file->PandoraFileTasks.cleanupWhenIdle{PandoraExternalCache.release(file)}};externalArchiveFile=null
        super.onDestroy()
    }
}
