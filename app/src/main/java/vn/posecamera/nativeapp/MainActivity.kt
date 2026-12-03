package vn.posecamera.nativeapp

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.math.*

class MainActivity : ComponentActivity() {
    private val gold = Color.rgb(255,214,90)
    private val green = Color.rgb(104,238,171)
    private val gray = Color.rgb(32,32,34)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var controller: LifecycleCameraController
    private lateinit var preview: PreviewView
    private lateinit var stage: FrameLayout
    private lateinit var holder: FrameLayout
    private lateinit var overlay: Overlay
    private lateinit var zoomBar: ZoomBar
    private lateinit var hud: TextView
    private lateinit var countdown: TextView
    private lateinit var timerButton: TextView
    private lateinit var aiButton: TextView
    private lateinit var ratioButton: TextView
    private lateinit var thumb: ImageView
    private lateinit var flashMask: View
    private var engine: PoseEngine? = null // accessed only on worker
    private var reference: Bitmap? = null
    private var target = emptyList<Joint>()
    private var live = emptyList<Joint>()
    private var alphaRef = .45f
    private var refScale = 1f
    private var offsetX = 0f; private var offsetY = 0f
    private var flipped = false; private var locked = false
    private var grid = true; private var bones = true; private var ai = false
    private var busyAi = false; private var revision = 0; private var cameraEpoch = 0
    private var lastScore: Int? = null; private var lastGood = 0L; private var holdSince = 0L
    private var auto = false; private var timerOn = false; private var seconds = 3; private var threshold = 85
    private var endAt = 0L; private var countAuto = false; private var shooting = false
    private var active = false; private var bound = false; private var modal = false
    private var front = false; private var flash = ImageCapture.FLASH_MODE_OFF
    private var ratio = 9f/16f
    private var lastUri: Uri? = null
    private var zoom = 1f; private var minZoom = 1f; private var maxZoom = 1f
    private val prefs by lazy { getSharedPreferences("pose-camera", MODE_PRIVATE) }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if(it) bindCamera() else tell("Cần quyền camera. Mở Cài đặt ứng dụng để cấp quyền.") }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri != null) {
            try {
                val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver,uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val f = min(1f, 1800f / max(info.size.width,info.size.height))
                    decoder.setTargetSize(max(1,(info.size.width*f).toInt()), max(1,(info.size.height*f).toInt()))
                }
                reference = image; resetRef(); refChanged()
            } catch(e: Exception) { tell("Không mở được ảnh mẫu: ${e.message}") }
        }
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
    private fun bg(color: Int, radius: Int = 24, stroke: Int? = null) = GradientDrawable().apply { setColor(color); cornerRadius=dp(radius).toFloat(); if(stroke!=null) setStroke(dp(2),stroke) }
    private fun text(s: String, size: Float = 14f) = TextView(this).apply { text=s; textSize=size; setTextColor(Color.WHITE); gravity=Gravity.CENTER; fontFeatureSettings="tnum" }
    private fun button(s: String, action: () -> Unit) = text(s,14f).apply { background=bg(gray); setPadding(dp(8),0,dp(8),0); isClickable=true; setOnClickListener { action() } }
    private fun tell(s: String) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor=Color.BLACK; window.navigationBarColor=Color.BLACK
        timerOn=prefs.getBoolean("timer",false); seconds=prefs.getInt("seconds",3).coerceIn(3,10)
        threshold=prefs.getInt("threshold",85).coerceIn(70,98)
        controller=LifecycleCameraController(this)
        controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        controller.setImageCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        // The viewport linked to PreviewView crops the JPEG to the visible frame.
        buildUi()
        controller.zoomState.observe(this) { state -> if(state != null) { val changed=abs(zoom-state.zoomRatio)>.015f; zoom=state.zoomRatio; minZoom=state.minZoomRatio; maxZoom=state.maxZoomRatio; if(changed)invalidateMatch(); zoomBar.invalidate() } }
        if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) bindCamera() else permission.launch(Manifest.permission.CAMERA)
        prefs.getString("lastPhoto",null)?.let { lastUri=Uri.parse(it); loadThumb() }
    }
    private fun buildUi() {
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val top=LinearLayout(this).apply { gravity=Gravity.CENTER; setPadding(dp(5),dp(4),dp(5),dp(4)) }
        fun addTop(v: TextView) { top.addView(v,LinearLayout.LayoutParams(0,dp(42),1f).apply{setMargins(dp(2),0,dp(2),0)}) }
        addTop(button("Lưới") { grid=!grid; overlay.invalidate() })
        ratioButton=button("9:16") { chooseRatio() }; addTop(ratioButton)
        addTop(button("Mẫu") { referenceMenu() })
        aiButton=button("AI") { aiMenu() }; addTop(aiButton)
        timerButton=button(if(timerOn) "${seconds}s" else "Giờ") { timerOn=!timerOn; saveTimer(); cancelCount(); timerLabel() }; addTop(timerButton)
        addTop(button("⚡") { cameraMenu() })
        root.addView(top)
        holder=FrameLayout(this); root.addView(holder,LinearLayout.LayoutParams(-1,0,1f))
        stage=FrameLayout(this).apply { clipChildren=true; setBackgroundColor(Color.rgb(18,18,18)) }
        holder.addView(stage,FrameLayout.LayoutParams(1,1,Gravity.CENTER))
        holder.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> resizeStage() }
        preview=PreviewView(this).apply { implementationMode=PreviewView.ImplementationMode.COMPATIBLE; scaleType=PreviewView.ScaleType.FILL_CENTER; controller=this@MainActivity.controller }
        stage.addView(preview,FrameLayout.LayoutParams(-1,-1))
        overlay=Overlay(); stage.addView(overlay,FrameLayout.LayoutParams(-1,-1))
        hud=text("",14f).apply { background=bg(0xB8000000.toInt(),14); setPadding(dp(12),dp(7),dp(12),dp(7)); visibility=View.GONE }
        stage.addView(hud,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply{topMargin=dp(10)})
        countdown=text("",68f).apply { setTextColor(gold); setShadowLayer(8f,0f,0f,Color.BLACK); visibility=View.GONE; isClickable=false }
        stage.addView(countdown,FrameLayout.LayoutParams(-1,-1))
        flashMask=View(this).apply { setBackgroundColor(Color.WHITE); visibility=View.GONE }
        stage.addView(flashMask,FrameLayout.LayoutParams(-1,-1))
        zoomBar=ZoomBar(); root.addView(zoomBar,LinearLayout.LayoutParams(-1,dp(58)))
        root.addView(text("ẢNH",11f).apply{setTextColor(gold); letterSpacing=.14f},LinearLayout.LayoutParams(-1,dp(18)))
        val bottom=FrameLayout(this).apply { setPadding(dp(24),dp(4),dp(24),dp(6)) }
        thumb=ImageView(this).apply { background=bg(gray,12); scaleType=ImageView.ScaleType.CENTER_CROP; clipToOutline=true; setImageResource(android.R.drawable.ic_menu_gallery); contentDescription="Ảnh vừa chụp và bộ sưu tập"; setOnClickListener { gallery() } }
        bottom.addView(thumb,FrameLayout.LayoutParams(dp(52),dp(52),Gravity.START or Gravity.CENTER_VERTICAL))
        val shutter=FrameLayout(this).apply { background=bg(Color.BLACK,60,Color.WHITE); contentDescription="Chụp ảnh"; isClickable=true; setOnClickListener{requestShot()} }
        shutter.addView(View(this).apply{background=bg(Color.WHITE,60)},FrameLayout.LayoutParams(-1,-1).apply{setMargins(dp(6),dp(6),dp(6),dp(6))})
        bottom.addView(shutter,FrameLayout.LayoutParams(dp(72),dp(72),Gravity.CENTER))
        bottom.addView(button("⇄") { switchCamera() }.apply{ textSize=25f; contentDescription="Đổi camera" },FrameLayout.LayoutParams(dp(52),dp(52),Gravity.END or Gravity.CENTER_VERTICAL))
        root.addView(bottom,LinearLayout.LayoutParams(-1,dp(86)))
        setContentView(root);timerLabel()
    }
    private fun resizeStage() {
        if(holder.width<=0 || holder.height<=0) return
        val w=min(holder.width.toFloat(),holder.height*ratio).roundToInt().coerceAtLeast(1)
        val h=(w/ratio).roundToInt().coerceAtMost(holder.height).coerceAtLeast(1)
        val p=stage.layoutParams as FrameLayout.LayoutParams
        if(p.width!=w||p.height!=h){p.width=w;p.height=h;stage.layoutParams=p;invalidateMatch()}
    }
    private fun bindCamera() {
        if(bound) return
        try { controller.bindToLifecycle(this); bound=true } catch(e: Exception){ tell("Không mở được camera: ${e.message}") }
    }
    private fun switchCamera() {
        if(shooting||!bound) return
        cancelCount(); auto=false; invalidateMatch(); val next=!front
        try { controller.cameraSelector=if(next) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA; front=next; controller.imageCaptureFlashMode=ImageCapture.FLASH_MODE_OFF; flash=ImageCapture.FLASH_MODE_OFF }
        catch(e: Exception){ tell("Camera này không được hỗ trợ") }
    }
    private fun chooseRatio() { dialog(AlertDialog.Builder(this).setTitle("Tỷ lệ ảnh").setItems(arrayOf("9:16","3:4","1:1")){_,i-> ratio=listOf(9f/16f,3f/4f,1f)[i]; ratioButton.text=listOf("9:16","3:4","1:1")[i]; resizeStage() }.setNegativeButton("Đóng",null).create()) }
    private fun timerLabel(){timerButton.text=if(timerOn) "${seconds}s" else "Giờ";timerButton.setTextColor(if(timerOn) gold else Color.WHITE)}
    private fun saveTimer(){prefs.edit().putBoolean("timer",timerOn).putInt("seconds",seconds).apply()}
    private fun cameraMenu() {
        val panel=panel()
        addLine(panel,"Flash: ${when(flash){ImageCapture.FLASH_MODE_AUTO->"Tự động";ImageCapture.FLASH_MODE_ON->"Bật";else->"Tắt"}}")
        val flashRow=LinearLayout(this)
        listOf("Tắt" to ImageCapture.FLASH_MODE_OFF,"Auto" to ImageCapture.FLASH_MODE_AUTO,"Bật" to ImageCapture.FLASH_MODE_ON).forEach{(name,value)-> flashRow.addView(button(name){ if(controller.cameraInfo?.hasFlashUnit()==true || value==ImageCapture.FLASH_MODE_OFF){flash=value;controller.imageCaptureFlashMode=value;tell("Flash: $name")}else tell("Camera không có flash") },LinearLayout.LayoutParams(0,dp(42),1f)) };panel.addView(flashRow)
        val ev=controller.cameraInfo?.exposureState
        if(ev!=null&&ev.isExposureCompensationSupported){val r=ev.exposureCompensationRange; addSeek(panel,"Phơi sáng EV",r.lower,r.upper,ev.exposureCompensationIndex){index->controller.cameraControl?.setExposureCompensationIndex(index)}}else addLine(panel,"Camera không hỗ trợ chỉnh EV")
        addToggle(panel,"Đếm ngược",timerOn){timerOn=it;saveTimer();timerLabel()}
        val radio=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
        listOf(3,5,10).forEach { n->radio.addView(RadioButton(this).apply{id=n;text="${n}s";setTextColor(Color.WHITE)}) };radio.check(seconds);radio.setOnCheckedChangeListener{_,id->seconds=id;saveTimer();timerLabel()};panel.addView(radio)
        addLine(panel,"Chạm khung camera để lấy nét · Dùng hai ngón tay để zoom khi ảnh mẫu đã khóa.")
        dialog(AlertDialog.Builder(this).setTitle("Camera").setView(panel).setPositiveButton("Xong",null).create())
    }
    private fun panel()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),dp(12))}
    private fun addLine(p:LinearLayout,s:String){p.addView(text(s,14f).apply{gravity=Gravity.START;setPadding(0,dp(10),0,dp(8))})}
    private fun addToggle(p:LinearLayout,s:String,v:Boolean,change:(Boolean)->Unit): Switch {return Switch(this).apply{text=s;setTextColor(Color.WHITE);isChecked=v;setPadding(0,dp(7),0,dp(7));setOnCheckedChangeListener{_,b->change(b)};p.addView(this,LinearLayout.LayoutParams(-1,-2))}}
    private fun addSeek(p:LinearLayout,name:String,low:Int,high:Int,v:Int,change:(Int)->Unit){
        val label=text("$name: $v",14f);p.addView(label)
        p.addView(SeekBar(this).apply{max=high-low;progress=v-low;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(seek:SeekBar){}
            override fun onStopTrackingTouch(seek:SeekBar){}
            override fun onProgressChanged(seek:SeekBar,value:Int,user:Boolean){label.text="$name: ${value+low}";if(user)change(value+low)}
        })})
    }
    private fun dialog(d:AlertDialog){auto=false;cancelCount();modal=true;d.setOnDismissListener{modal=false;invalidateMatch()};d.show()}
    private fun referenceMenu(){
        val p=panel();addLine(p,if(reference==null) "Chưa chọn ảnh mẫu" else "Kéo 1 ngón để di chuyển, chụm 2 ngón để đổi kích thước.")
        lateinit var d: AlertDialog
        p.addView(button("+ Chọn ảnh từ máy"){d.dismiss();picker.launch(arrayOf("image/*"))},LinearLayout.LayoutParams(-1,dp(44)))
        addSeek(p,"Độ trong suốt (%)",0,100,(alphaRef*100).roundToInt()){alphaRef=it/100f;overlay.invalidate()}
        addSeek(p,"Kích thước (%)",25,400,(refScale*100).roundToInt()){refScale=it/100f;invalidateMatch();overlay.invalidate()}
        addToggle(p,"Lật ảnh mẫu",flipped){flipped=it;invalidateMatch();overlay.invalidate()}
        addToggle(p,"Khóa ảnh mẫu",locked){locked=it}
        p.addView(button("Đặt lại vị trí và tỷ lệ"){resetRef();invalidateMatch();overlay.invalidate();d.dismiss()},LinearLayout.LayoutParams(-1,dp(44)))
        p.addView(button("Xóa ảnh mẫu"){reference=null;target=emptyList();refChanged();d.dismiss()},LinearLayout.LayoutParams(-1,dp(44)).apply{topMargin=dp(6)})
        d=AlertDialog.Builder(this).setTitle("Ảnh tham chiếu").setView(p).setPositiveButton("Xong",null).create();dialog(d)
    }
    private fun resetRef(){refScale=1f;offsetX=0f;offsetY=0f;flipped=false;locked=false}
    private fun aiMenu(){
        val p=panel();addLine(p,"AI xử lý cục bộ · Không gửi ảnh ra Internet")
        val a=addToggle(p,"Bật AI chấm điểm",ai){ setAi(it) }
        addToggle(p,"Hiện khung xương",bones){bones=it;overlay.invalidate()}
        addSeek(p,"Ngưỡng tự chụp (%)",70,98,threshold){threshold=it;prefs.edit().putInt("threshold",it).apply()}
        addLine(p,"Giữ đúng dáng 1 giây. Chụp một ảnh rồi tự tắt. Đếm ngược bật/tắt ở nút Giờ.")
        lateinit var d:AlertDialog
        p.addView(button("Bật tự động chụp"){if(!a.isChecked||target.isEmpty()){tell("Bật AI, chọn ảnh mẫu có đủ cơ thể và đợi nhận diện.");return@button};d.dismiss();auto=true;holdSince=0L;showStatus("Tự chụp · Chờ đúng dáng")},LinearLayout.LayoutParams(-1,dp(44)))
        d=AlertDialog.Builder(this).setTitle("AI Pose").setView(p).setPositiveButton("Xong",null).create();dialog(d)
    }
    private fun setAi(v:Boolean){ai=v;aiButton.setTextColor(if(v)gold else Color.WHITE);auto=false;cancelCount();invalidateMatch();if(v){showStatus("Đang chuẩn bị AI…");refChanged()}else{hud.visibility=View.GONE;target=emptyList();live=emptyList();overlay.invalidate()}}
    private fun refChanged(){revision++;target=emptyList();auto=false;invalidateMatch();overlay.invalidate();if(ai)showStatus(if(reference==null)"Chọn ảnh mẫu" else "Đang nhận diện ảnh mẫu…")}
    private fun invalidateMatch(){cameraEpoch++;lastScore=null;lastGood=0L;holdSince=0L;live=emptyList();if(countAuto)cancelCount();overlay.invalidate()}
    private fun showStatus(s:String){hud.text=s;hud.visibility=if(ai)View.VISIBLE else View.GONE}
    private fun scaled(b:Bitmap):Bitmap {val f=min(1f,480f/max(b.width,b.height));return if(f<1f)Bitmap.createScaledBitmap(b,max(1,(b.width*f).toInt()),max(1,(b.height*f).toInt()),true) else b}
    private var analyzedRevision=-1
    private fun processAi(){
        if(!active||!ai||busyAi||shooting||zoomBar.expanded||!bound)return
        val rev=revision;val epoch=cameraEpoch;val analyzeRef=analyzedRevision!=rev;val ref=reference
        val frame=if(analyzeRef)ref else preview.bitmap
        if(frame==null){if(analyzeRef){analyzedRevision=rev;showStatus("Chọn ảnh mẫu")};return}
        val image=scaled(frame);busyAi=true
        if(!analyzeRef && image!==frame)frame.recycle()
        worker.execute {
            var result=emptyList<Joint>();var error:String?=null
            try{val e=engine?:PoseEngine(applicationContext).also{engine=it};result=e.detect(image)}catch(e:Throwable){error=e.message?:"Không khởi tạo được AI"}
            finally{if(!analyzeRef || image!==ref)image.recycle()}
            main.post{
                busyAi=false
                if(!ai||isDestroyed||rev!=revision)return@post
                if(error!=null){auto=false;cancelCount();ai=false;aiButton.setTextColor(Color.WHITE);hud.text="Lỗi AI · bật lại để thử";hud.visibility=View.VISIBLE;tell("Lỗi AI: $error");return@post}
                if(analyzeRef){target=result;analyzedRevision=rev;showStatus(if(target.isEmpty())"Không nhận diện được ảnh mẫu" else "Đưa người vào khung")}
                else if(epoch==cameraEpoch){live=result;assess()}
                overlay.invalidate()
            }
        }
    }
    private fun assess(){
        val w=stage.width.toFloat();val h=stage.height.toFloat();if(w<=0||h<=0)return
        val t=overlay.targetPoints();val l=overlay.livePoints();val s=PoseMath.score(t,l);lastScore=s;val now=SystemClock.elapsedRealtime()
        if(s==null){lastGood=0L;holdSince=0L;if(countAuto)cancelCount();showStatus(if(target.isEmpty())"Chọn ảnh mẫu rõ người" else "Cần thấy rõ tay, chân và thân");return}
        val good=s>=threshold;lastGood=now;hud.setTextColor(if(good)green else Color.WHITE);showStatus("$s / 100${if(auto) " · Tự chụp" else ""}")
        if(!good){holdSince=0L;if(countAuto)cancelCount();return}
        if(auto&&!modal&&endAt==0L){if(holdSince==0L)holdSince=now;else if(now-holdSince>=1000L)beginShot(true)}
    }
    private val tick=object:Runnable{override fun run(){if(!active)return;processAi();val now=SystemClock.elapsedRealtime();if(endAt>0){if(countAuto&&(!ai||!auto||(lastScore?:-1)<threshold||now-lastGood>1200L)){cancelCount()}else if(now>=endAt){cancelCount();capture()}else{countdown.text=ceil((endAt-now)/1000.0).toInt().toString()}};if(auto&&now-lastGood>1200L)holdSince=0L;main.postDelayed(this,220)}}
    private fun requestShot(){if(endAt>0){auto=false;cancelCount();return};auto=false;beginShot(false)}
    private fun beginShot(automatic:Boolean){if(!bound||!active||shooting||modal)return;countAuto=automatic;if(!timerOn){capture();return};endAt=SystemClock.elapsedRealtime()+seconds*1000L;countdown.text=seconds.toString();countdown.visibility=View.VISIBLE}
    private fun cancelCount(){endAt=0L;countAuto=false;holdSince=0L;if(::countdown.isInitialized)countdown.visibility=View.GONE}
    private fun capture(){
        if(!bound||!active||shooting||modal)return
        auto=false;cancelCount();shooting=true
        val name="Pose_${System.currentTimeMillis()}.jpg"
        val values=ContentValues().apply{put(MediaStore.Images.Media.DISPLAY_NAME,name);put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");put(MediaStore.Images.Media.RELATIVE_PATH,"DCIM/Pose Camera")}
        val options=ImageCapture.OutputFileOptions.Builder(contentResolver,MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values).build()
        try { controller.takePicture(options,ContextCompat.getMainExecutor(this),object:ImageCapture.OnImageSavedCallback{
            override fun onImageSaved(output:ImageCapture.OutputFileResults){shooting=false;output.savedUri?.let{lastUri=it;prefs.edit().putString("lastPhoto",it.toString()).apply();loadThumb()};flashMask.alpha=.85f;flashMask.visibility=View.VISIBLE;flashMask.animate().alpha(0f).setDuration(150).withEndAction{flashMask.visibility=View.GONE}.start();tell("Đã lưu vào Gallery")}
            override fun onError(exception:ImageCaptureException){shooting=false;tell("Không chụp được: ${exception.message}")}
        }) }catch(e:Exception){shooting=false;tell("Camera chưa sẵn sàng")}
    }
    private fun loadThumb(){val uri=lastUri?:return;worker.execute{val b=try{contentResolver.loadThumbnail(uri,android.util.Size(160,160),null)}catch(e:Exception){null};main.post{if(lastUri==uri&&!isDestroyed){if(b!=null)thumb.setImageBitmap(b)else thumb.setImageResource(android.R.drawable.ic_menu_gallery)}}}}
    private fun gallery(){
        val uri=lastUri
        if(uri==null){try{startActivity(Intent(Intent.ACTION_VIEW,MediaStore.Images.Media.EXTERNAL_CONTENT_URI).setType("image/*"))}catch(e:Exception){tell("Mở Gallery của máy để xem ảnh.")};return}
        dialog(AlertDialog.Builder(this).setTitle("Ảnh đã lưu trong Gallery").setItems(arrayOf("Mở ảnh trong Gallery","Chia sẻ ảnh","Xóa ảnh vừa chụp")){_,i->when(i){0->try{startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))}catch(e:Exception){tell("Mở Gallery để xem ảnh")};1->startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Chia sẻ ảnh"));2->dialog(AlertDialog.Builder(this).setTitle("Xóa ảnh khỏi Gallery?").setMessage("Ảnh vừa chụp sẽ bị xóa khỏi bộ sưu tập của máy.").setNegativeButton("Hủy",null).setPositiveButton("Xóa"){_,_->try{if(contentResolver.delete(uri,null,null)>0){lastUri=null;prefs.edit().remove("lastPhoto").apply();thumb.setImageResource(android.R.drawable.ic_menu_gallery)}else tell("Ảnh không còn tồn tại")}catch(e:Exception){tell("Hãy xóa ảnh trong Gallery")}}.create())}}.setNegativeButton("Đóng",null).create())
    }
    private fun changeZoom(z:Float){if(!bound)return;val value=z.coerceIn(minZoom,maxZoom);if(abs(value-zoom)<.006f)return;zoom=value;controller.setZoomRatio(value);invalidateMatch();zoomBar.invalidate()}
    override fun onResume(){super.onResume();active=true;main.removeCallbacks(tick);main.post(tick)}
    override fun onPause(){active=false;auto=false;cancelCount();main.removeCallbacks(tick);invalidateMatch();super.onPause()}
    override fun onDestroy(){main.removeCallbacksAndMessages(null);worker.execute{engine?.close();engine=null};worker.shutdown();super.onDestroy()}
    override fun onKeyDown(keyCode:Int,event:KeyEvent):Boolean {if(keyCode==KeyEvent.KEYCODE_VOLUME_UP||keyCode==KeyEvent.KEYCODE_VOLUME_DOWN){if(event.repeatCount==0&&!modal)requestShot();return true};return super.onKeyDown(keyCode,event)}
    private inner class Overlay:View(this@MainActivity){
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private var lastX=0f;private var lastY=0f
        private val pinch=ScaleGestureDetector(this@MainActivity,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){override fun onScale(d:ScaleGestureDetector):Boolean{refScale=(refScale*d.scaleFactor).coerceIn(.25f,4f);invalidateMatch();invalidate();return true}})
        private fun refRect():RectF? {val b=reference?:return null;val f=min(width.toFloat()/b.width,height.toFloat()/b.height)*refScale;val w=b.width*f;val h=b.height*f;val x=width/2f+offsetX;val y=height/2f+offsetY;return RectF(x-w/2,y-h/2,x+w/2,y+h/2)}
        private fun visibleJoint(p:Joint,x:Float,y:Float)=Joint(x,y,if(x in 0f..width.toFloat()&&y in 0f..height.toFloat())p.confidence else 0f)
        fun targetPoints():List<Joint>{val r=refRect()?:return emptyList();val points=if(flipped)PoseMath.mirror(target)else target;return points.map{visibleJoint(it,r.left+it.x*r.width(),r.top+it.y*r.height())}}
        fun livePoints():List<Joint> = live.map{visibleJoint(it,it.x*width,it.y*height)}
        override fun onDraw(c:Canvas){super.onDraw(c);val b=reference;val r=refRect();if(b!=null&&r!=null){paint.alpha=(alphaRef*255).toInt();c.save();if(flipped)c.scale(-1f,1f,r.centerX(),r.centerY());c.drawBitmap(b,null,r,paint);c.restore();paint.alpha=255}
            if(grid){paint.color=0x66FFFFFF;paint.strokeWidth=dp(1).toFloat();for(i in 1..2){c.drawLine(width*i/3f,0f,width*i/3f,height.toFloat(),paint);c.drawLine(0f,height*i/3f,width.toFloat(),height*i/3f,paint)}}
            if(ai&&bones){drawPose(c,targetPoints(),gold);drawPose(c,livePoints(),green)}
        }
        private fun drawPose(c:Canvas,points:List<Joint>,color:Int){if(points.size<33)return;paint.color=color;paint.strokeWidth=dp(2).toFloat();paint.strokeCap=Paint.Cap.ROUND;for((a,b)in PoseMath.edges){val p=points[a];val q=points[b];if(PoseMath.good(p)&&PoseMath.good(q))c.drawLine(p.x,p.y,q.x,q.y,paint)};for(i in listOf(0,11,12,13,14,15,16,23,24,25,26,27,28,31,32)){val p=points[i];if(PoseMath.good(p))c.drawCircle(p.x,p.y,dp(3).toFloat(),paint)}}
        override fun onTouchEvent(e:MotionEvent):Boolean{if(reference==null||locked)return false;pinch.onTouchEvent(e);when(e.actionMasked){MotionEvent.ACTION_DOWN->{lastX=e.x;lastY=e.y;return true};MotionEvent.ACTION_MOVE->{if(e.pointerCount==1&&!pinch.isInProgress){offsetX=(offsetX+e.x-lastX).coerceIn(-width.toFloat(),width.toFloat());offsetY=(offsetY+e.y-lastY).coerceIn(-height.toFloat(),height.toFloat());invalidateMatch();invalidate()};lastX=e.x;lastY=e.y};MotionEvent.ACTION_POINTER_UP->{val idx=if(e.actionIndex==0)1 else 0;if(idx<e.pointerCount){lastX=e.getX(idx);lastY=e.getY(idx)}}};return true}
    }
    private inner class ZoomBar:View(this@MainActivity){
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG);var expanded=false;private set
        private var startX=0f;private var startZoom=1f;private var moved=false
        private val hide=Runnable{expanded=false;invalidate()}
        private val expand=Runnable{expanded=true;performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);invalidate()}
        init{contentDescription="Zoom camera. Chạm mức zoom, giữ hoặc kéo ngang để mở vòng xoay.";isClickable=true}
        private fun presets()=listOf(.5f,1f,2f,3f,5f).filter{it>=minZoom-.01f&&it<=maxZoom+.01f}.ifEmpty{listOf(minZoom)}
        private fun label(z:Float)=if(abs(z-round(z))<.01f)"${z.toInt()}×" else String.format(java.util.Locale.US,"%.1f×",z)
        override fun onDraw(c:Canvas){super.onDraw(c);val mid=width/2f;val cy=height/2f;paint.textAlign=Paint.Align.CENTER;paint.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            if(!expanded){val levels=presets();val spacing=min(dp(50).toFloat(),width/(levels.size+1f));levels.forEachIndexed{i,z->val x=mid+(i-(levels.size-1)/2f)*spacing;val selected=abs(zoom-z)<.08;paint.color=if(selected)0xFF383222.toInt()else 0xFF202022.toInt();c.drawCircle(x,cy,dp(19).toFloat(),paint);paint.color=if(selected)gold else Color.WHITE;paint.textSize=dp(13).toFloat();c.drawText(label(z),x,cy+dp(5),paint)};if(levels.none{abs(it-zoom)<.08}){paint.color=gold;paint.textSize=dp(11).toFloat();c.drawText(label(zoom),mid,dp(10).toFloat(),paint)}}
            else{paint.color=0xFF151515.toInt();c.drawRoundRect(0f,0f,width.toFloat(),height.toFloat(),dp(20).toFloat(),dp(20).toFloat(),paint);val pos=ln(zoom.toDouble())/.045;val space=dp(18);for(i in floor(pos).toInt()-24..ceil(pos).toInt()+24){val value=exp(i*.045);if(value<minZoom||value>maxZoom)continue;val x=mid+((i-pos)*space).toFloat();val offset=(x-mid)/width;val y=dp(9)+offset*offset*dp(42);paint.color=0xFF999999.toInt();paint.strokeWidth=dp(1).toFloat();c.drawLine(x,y,x,y+dp(if(i%5==0)18 else 10),paint)};paint.color=gold;paint.strokeWidth=dp(2).toFloat();c.drawLine(mid,dp(2).toFloat(),mid,dp(29).toFloat(),paint);paint.textSize=dp(19).toFloat();c.drawText(label(zoom),mid,height-dp(5).toFloat(),paint)}
        }
        override fun performClick():Boolean{super.performClick();return true}
        override fun onTouchEvent(e:MotionEvent):Boolean{when(e.actionMasked){MotionEvent.ACTION_DOWN->{removeCallbacks(hide);startX=e.x;startZoom=zoom;moved=false;postDelayed(expand,200);return true};MotionEvent.ACTION_MOVE->{val delta=e.x-startX;if(abs(delta)>dp(5)){moved=true;removeCallbacks(expand);expanded=true;changeZoom((startZoom*exp(-delta/dp(150).toFloat())).coerceIn(minZoom,maxZoom));invalidate()}};MotionEvent.ACTION_UP->{removeCallbacks(expand);if(!expanded&&!moved){val levels=presets();val spacing=min(dp(50).toFloat(),width/(levels.size+1f));val i=((e.x-width/2f)/spacing+(levels.size-1)/2f).roundToInt().coerceIn(0,levels.lastIndex);changeZoom(levels[i]);performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);performClick()};postDelayed(hide,450)};MotionEvent.ACTION_CANCEL->{removeCallbacks(expand);postDelayed(hide,100)}};return true}
    }
}
