package com.example.talk_adventure.ui.fragment1

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Environment
import android.util.Log
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.talk_adventure.MyApplication.Companion.context
import com.example.talk_adventure.R
import com.example.talk_adventure.adapter.Card
import com.example.talk_adventure.adapter.Word2Adapter
import com.example.talk_adventure.adapter.Word3Adapter
import com.example.talk_adventure.adapter.Word4Adapter
import com.example.talk_adventure.tool.PlayerService
import com.google.common.collect.ImmutableMap
import com.google.mlkit.samples.vision.digitalink.kotlin.DrawingView
import com.google.mlkit.samples.vision.digitalink.kotlin.StatusTextView
import com.google.mlkit.samples.vision.digitalink.kotlin.StrokeManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.iflytek.cloud.ErrorCode
import com.iflytek.cloud.InitListener
import com.iflytek.cloud.RecognizerResult
import com.iflytek.cloud.SpeechConstant
import com.iflytek.cloud.SpeechError
import com.iflytek.cloud.SpeechRecognizer
import com.iflytek.cloud.ui.RecognizerDialog
import com.iflytek.cloud.ui.RecognizerDialogListener
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.node.ModelNode
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

class ExploreActivity : AppCompatActivity() , StrokeManager.DownloadedModelsChangedListener {
    lateinit var imgbut : ImageButton
    lateinit var sceneView : SceneView
    lateinit var voicetext : TextView
    private var TAG = "ExploreActivity";
    private lateinit var  mIat : SpeechRecognizer;// 语音听写对象
    private lateinit var mIatDialog : RecognizerDialog;// 语音听写UI

    // 用HashMap存储听写结果
    private var  mIatResults = HashMap<String, String>()

    private lateinit var  mSharedPreferences : SharedPreferences;//缓存

    private var mEngineType = SpeechConstant.TYPE_CLOUD;// 引擎类型
    private var language = "en_us";//识别语言英语

    private var resultType = "json";//结果内容数据格式

    val strokeManager = StrokeManager()

    lateinit var voicell : LinearLayout
    lateinit var drawll : LinearLayout
    lateinit var jointll : LinearLayout
    lateinit var Envrioslc : LinearLayout
    lateinit var voiceslc : LinearLayout
    lateinit var wordvoice: ImageButton
    lateinit var envir : TextView
    lateinit var cardSwapView: CardSwapView
    lateinit var word1 : String
    lateinit var recyclerView  : RecyclerView
    lateinit var recyclerView1: RecyclerView
    val cardlist = ArrayList<Card>()
    val cardlist1 = ArrayList<Card>()
    val cardlist2 = ArrayList<Card>()
    var voicepath = ""
    lateinit var wordc1 : TextView
    lateinit var worde1 : TextView
    lateinit var wordvoice1 : ImageButton
    lateinit var pass1 : ImageButton
    lateinit var spell : LinearLayout
    lateinit var wordc2 : TextView
    lateinit var worde2 : TextView
    lateinit var wordvoice2 : ImageButton
    lateinit var pass2 : ImageButton
    lateinit var voice : LinearLayout
    lateinit var wordc3 : TextView
    lateinit var worde3 : TextView
    lateinit var wordvoice3 : ImageButton
    lateinit var pass3 : ImageButton
    lateinit var draw : LinearLayout
    lateinit var recyclerView2: RecyclerView
    lateinit var drawslc : LinearLayout
    lateinit var drawtext : TextView
    //选择单词记录标志
     var str1 = ""
    var str2 = ""
    var str3 = ""
    var str4 = ""
    //记录选择的单词
    var words = ""
    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_explore)
        sceneView = findViewById<SceneView>(R.id.sceneView)
        imgbut = findViewById(R.id.imgbtvc)
        voicetext = findViewById(R.id.tv_result)
        voicell = findViewById(R.id.voicell)
        drawll = findViewById(R.id.drawll)
        jointll = findViewById(R.id.jointll)
        Envrioslc = findViewById(R.id.envrioslc)
        envir = findViewById(R.id.envrionment)
        cardSwapView = findViewById(R.id.cardview)
        voiceslc = findViewById(R.id.voiceslc)
        wordvoice = findViewById(R.id.wordvoice)
        recyclerView = findViewById(R.id.recyview2)
        recyclerView1 = findViewById(R.id.recyview3)
        //三个意思布局显示
        worde1 = findViewById(R.id.worde1)
        wordc1 = findViewById(R.id.wordc1)
        pass1 = findViewById(R.id.pass1)
        wordvoice1 = findViewById(R.id.wordvoice1)
        spell = findViewById(R.id.spell)
        worde2 = findViewById(R.id.worde2)
        wordc2 = findViewById(R.id.wordc2)
        pass2 = findViewById(R.id.pass2)
        wordvoice2 = findViewById(R.id.wordvoice2)
        voice = findViewById(R.id.voice)
        worde3 = findViewById(R.id.worde3)
        wordc3 = findViewById(R.id.wordc3)
        pass3 = findViewById(R.id.pass3)
        wordvoice3 = findViewById(R.id.wordvoice3)
        draw = findViewById(R.id.draw)
        recyclerView2 = findViewById(R.id.recyview4)
        drawslc = findViewById(R.id.drawslc)
        drawtext = findViewById(R.id.drawtext)

        //传人模型
        word1 = intent.getStringExtra("word1").toString()
        //models/noodle.glb ,对路径进行处理
        var pathtry = word1
        pathtry = pathtry.split("/").last()
        pathtry = pathtry.split(".")[0]
        str4 = pathtry

        show2(word1)

        //先隐藏视图
        jointll.visibility = View.GONE
        spell.visibility = View.GONE
        voiceslc.visibility = View.GONE
        voicell.visibility = View.GONE
        voice.visibility = View.GONE
        drawslc.visibility = View.GONE
        drawll.visibility = View.GONE
        draw.visibility = View.GONE

        wordvoice1.setOnClickListener{
            player1(str1)
        }

        pass1.setOnClickListener{
            spell.visibility = View.GONE
            voiceslc.visibility = View.VISIBLE
            init1() //初始化数据
            val layoutManager1 = LinearLayoutManager(this)
            layoutManager1.orientation = LinearLayoutManager.HORIZONTAL
            recyclerView1.layoutManager = layoutManager1
            val adapter1 = context?.let { Word3Adapter(it,cardlist1) }
            recyclerView1.adapter = adapter1
            adapter1?.onCheckPassListener = object : Word3Adapter.OnCheckPassListener {
                override fun onCheckPassed(string: String) {
                    //加入音标
                    voicetext.text =standara(string)
                    voicepath = string
                    voiceslc.visibility = View.GONE
                    voicell.visibility = View.VISIBLE
                    //播放对应读音
                    Player(string)
                }
            }
        }
        wordvoice2.setOnClickListener{
            player2(str2)
        }
        pass2.setOnClickListener{
            voice.visibility = View.GONE
            drawslc.visibility = View.VISIBLE
            init2() //初始化数据
            val layoutManager2 = LinearLayoutManager(this)
            layoutManager2.orientation = LinearLayoutManager.HORIZONTAL
            recyclerView2.layoutManager = layoutManager2
            val adapter2 = context?.let { Word4Adapter(it,cardlist2) }
            recyclerView2.adapter = adapter2
            adapter2?.onCheckPassListener = object : Word4Adapter.OnCheckPassListener {
                override fun onCheckPassed(string: String) {
                    drawtext.text = "绘画："+string
                    drawslc.visibility = View.GONE
                    drawll.visibility = View.VISIBLE
                    str3 = string
                }
            }
        }
        wordvoice3.setOnClickListener{
            player3(str3)
        }
       pass3.setOnClickListener{
           words = str4 + "," + str3 + ","+ str2 + "," + str1
           startActivity(Intent(this,CustomCardActivity::class.java).putExtra("words",words))
       }
        init() //初始化数据
        val layoutManager = LinearLayoutManager(this)
        layoutManager.orientation = LinearLayoutManager.HORIZONTAL
        recyclerView.layoutManager = layoutManager
        val adapter = context?.let { Word2Adapter(it,cardlist) }
        recyclerView.adapter = adapter
        adapter?.onCheckPassListener = object : Word2Adapter.OnCheckPassListener {
            override fun onCheckPassed(string: String) {
                //视图处理
                Envrioslc.visibility = View.GONE
                jointll.visibility = View.VISIBLE
                worde1.text = string
                wordc1.text = translate1(string)
                str1 = string
                //切主线程更新ui
                runOnUiThread {
                    envir.text = "排序："+string
                }
                //暂时传人forest
                //打乱单词
                var a = cardSwapView.shuffleString(string)
                for (i in 0..(a.size-1)){
                   // Log.d("main4","${a[i]}")
                    cardSwapView.addCard(a[i].toString())
                }
                var path =""
                when(string){
                    "lawn" -> path = "environments/grassland.hdr"
                    "school" -> path = "environments/school.hdr"
                    "mountain" -> path = "environments/mountain.hdr"
                    "balcony" -> path = "environments/balcony.hdr"
                    "gym" -> path = "environments/gym.hdr"
                    "room" -> path = "environments/room.hdr"
                    "street" -> path = "environments/street.hdr"
                    "park" -> path = "environments/park.hdr"
                    "beach" -> path = "environments/beach.hdr"
                }
                //排序监听
                cardSwapView.onCheckPassListener = object :CardSwapView.OnCheckPassListener{
                    override fun onCheckPassed() {
                        jointll.visibility = View.GONE
                        spell.visibility = View.VISIBLE
                        environ(path)
                    }
                }
            }
        }

        wordvoice.setOnClickListener{
            //播放对应读音
            Player(voicepath)
        }
/*
        //先隐藏ll布局
        jointll.visibility = View.GONE
        drawll.visibility = View.GONE
        voicell.visibility = View.GONE
        voiceslc.visibility = View.GONE
*/
        //用协程加载3d场景
        environ("environments/blank.hdr")

        //录音权限请求
        initPermission()
        //开启语音识别
        imgbut.setOnClickListener{
            //缩放动画
            show1(imgbut)
            if (null == mIat) {
                // 创建单例失败，与 21001 错误为同样原因，参考 http://bbs.xfyun.cn/forum.php?mod=viewthread&tid=9688
                showMsg("创建对象失败，请确认 libmsc.so 放置正确，且有调用 createUtility 进行初始化")
                return@setOnClickListener
            }
            mIatResults.clear() //清除数据
            setParam() // 设置参数
            mIatDialog!!.setListener(mRecognizerDialogListener) //设置监听
            mIatDialog!!.show() // 显示对话框
        }
        // 使用SpeechRecognizer对象，可根据回调消息自定义界面；
        mIat = SpeechRecognizer.createRecognizer(this, mInitListener)
        // 使用UI听写功能，请根据sdk文件目录下的notice.txt,放置布局文件和图片资源
        mIatDialog = RecognizerDialog(this, mInitListener)
        mSharedPreferences = getSharedPreferences(
            "art",
            MODE_PRIVATE
        )
        //手写识别
        val drawingView = findViewById<DrawingView>(R.id.drawing_view)
        val statusTextView = findViewById<StatusTextView>(R.id.status_text_view)
        drawingView.setStrokeManager(strokeManager)
        statusTextView.setStrokeManager(strokeManager)
        //手写结果监听处理
       statusTextView.ondrawPassListener = object : StatusTextView.OndrawPassListener{
           override fun ondrawPassed(string: String) {
               drawll.visibility = View.GONE
               draw.visibility = View.VISIBLE
              worde3.text = string
               wordc3.text = translate3(string)
               str3 = string
           }
       }
        strokeManager.setStatusChangedListener(statusTextView)
        strokeManager.setContentChangedListener(drawingView)
        strokeManager.setDownloadedModelsChangedListener(this)
        strokeManager.setClearCurrentInkAfterRecognition(true)
        strokeManager.setTriggerRecognitionAfterInput(false)
        strokeManager.refreshDownloadedModelsStatus()
        //设置识别英语模型
        strokeManager.setActiveModel("en-AU")
        //初始设置
        strokeManager.reset()
        //下载模型
        strokeManager.download()

    }
    fun standara(str: String) : String{
        var text = ""
        when(str){
            "rabbit" -> {
               text = "$str   /ˈræbɪt/"
            }
            "football" -> {
                text = "$str  /ˈfʊtbɔːl/"
            }
            "egg" -> {
                text = "$str   /ɛɡ/"
            }

            "bread" -> {
                text = "$str   /bred/"
            }
            "basketball" -> {
                text = "$str /ˈbɑːskɪtbɔːl/"
            }

            "butterfly" -> {
                text = "$str /ˈbʌtəflaɪ/"
            }

            "flower" -> {
                text = "$str    /ˈflaʊə(r)/"
            }

            "corn" -> {
                text = "$str   /kɔːn/"
            }

            "hamburger" -> {
                text = "$str /ˈhæmbɜːɡə/"
            }
        }

        return text
    }
    fun Player(str : String){
        when (str) {
            "rabbit" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.rabbite
                    ) // 设置音频URL}
                startService(intent)
            }

            "football" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.footballe
                    ) // 设置音频URL}
                startService(intent)
            }
            "egg" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.egge
                    ) // 设置音频URL}
                startService(intent)
            }

            "bread" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.breade
                    ) // 设置音频URL}
                startService(intent)
            }
            "basketball" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.basketballe
                    ) // 设置音频URL}
                startService(intent)
            }

            "butterfly" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.butterflye
                    ) // 设置音频URL}
                startService(intent)
            }

            "flower" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.flowere
                    ) // 设置音频URL}
                startService(intent)
            }

            "corn" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.corne
                    ) // 设置音频URL}
                startService(intent)
            }

            "hamburger" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.hamburgere
                    ) // 设置音频URL}
                startService(intent)
            }
        }
    }
    fun init(){
            cardlist.add(Card("lawn",R.drawable.wordbg))
            cardlist.add(Card("park",R.drawable.wordbg))
            cardlist.add(Card("beach",R.drawable.wordbg))
            cardlist.add(Card("balcony",R.drawable.wordbg))
            cardlist.add(Card("school",R.drawable.wordbg))
            cardlist.add(Card("mountain",R.drawable.wordbg))
            cardlist.add(Card("gym",R.drawable.wordbg))
            cardlist.add(Card("room",R.drawable.wordbg))
    }
    fun init1(){
            cardlist1.add(Card("butterfly",R.drawable.wordbg))
            cardlist1.add(Card("egg",R.drawable.wordbg))
            cardlist1.add(Card("bread",R.drawable.wordbg))
            cardlist1.add(Card("flower",R.drawable.wordbg))
            cardlist1.add(Card("rabbit",R.drawable.wordbg))
            cardlist1.add(Card("football",R.drawable.wordbg))
            cardlist1.add(Card("corn",R.drawable.wordbg))
            cardlist1.add(Card("hamburger",R.drawable.wordbg))
    }
    fun init2(){
            cardlist2.add(Card("chase",R.drawable.wordbg))
            cardlist2.add(Card("hatch",R.drawable.wordbg))
            cardlist2.add(Card("eat",R.drawable.wordbg))
            cardlist2.add(Card("collect",R.drawable.wordbg))
            cardlist2.add(Card("cook",R.drawable.wordbg))
            cardlist2.add(Card("buy",R.drawable.wordbg))
            cardlist2.add(Card("perform",R.drawable.wordbg))
            cardlist2.add(Card("watch",R.drawable.wordbg))
            cardlist2.add(Card("travel",R.drawable.wordbg))
            cardlist2.add(Card("explore",R.drawable.wordbg))
    }

    fun environ(str : String){
        lifecycleScope.launch {
            sceneView.environmentLoader.loadHDREnvironment(str).apply {
                sceneView.indirectLight = this?.indirectLight
                sceneView.skybox = this?.skybox
            }
            sceneView.cameraNode.apply {
                position = Position(z = 12.0f)
            }
        }
    }

    fun  show1(imgbt: ImageButton) {
        //缩放动画
        val scaleX = PropertyValuesHolder.ofFloat("scaleX", 0.8f, 1f)
        val scaleY = PropertyValuesHolder.ofFloat("scaleY", 0.8f, 1f)
        ObjectAnimator.ofPropertyValuesHolder(imgbt, scaleX, scaleY).apply {
            duration = 150
            start()
        }
        //轻微震动
        imgbt.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
    }
    //加载一个模型
    fun show2(str1 : String){
        //清除原有的模型
        sceneView.clearChildNodes()
        val modelInstance = sceneView.modelLoader.createModelInstance(str1)
        // 加载 GLB 模型1
        val modelNode = ModelNode(
            modelInstance, true, 0.01f, Position(x = 0.0f,y=0.0f,z = 0.0f)
            // 自动播放动画（如果模型有动画）
            // 调整模型尺寸
            // 模型居中
        )
        modelNode.center
        modelNode.scale = Scale(0.01f)
        sceneView.addChildNode(modelNode)

    }
    //加载两个模型
    fun show3(str1 : String,str2: String){
        //清除原有的模型
        sceneView.clearChildNodes()
        val modelInstance = sceneView.modelLoader.createModelInstance(str1)
        val modelInstance2 = sceneView.modelLoader.createModelInstance(str2)
        // 加载 GLB 模型1
        if (str1=="models/dog.glb"){
           //模型相差太大，位置不会处理，不加载了
        }else{
            val modelNode = ModelNode(
                modelInstance,  true, 0.03f, Position(x = -2.0f,y=0.0f,z = 0.0f)
                // 自动播放动画（如果模型有动画）
                // 调整模型尺寸
                // 模型居中
            )
            // modelNode.scale = Scale(0.01f)
            sceneView.addChildNode(modelNode)
        }

        // 加载 GLB 模型2
        val modelNode2 = ModelNode(
            modelInstance2, true, 0.03f, Position(x = 1.0f,y=0.0f,z = 0.0f)
            // 自动播放动画（如果模型有动画）
            // 调整模型尺寸
            // 模型居中
        )
       // modelNode2.size
       // modelNode2.scale = Scale(0.05f)
        sceneView.addChildNode(modelNode2)

    }
    private fun initPermission() {
        val permissions = arrayOf<String>(
            android.Manifest.permission.RECORD_AUDIO,
            android.Manifest.permission.ACCESS_NETWORK_STATE,
            android.Manifest.permission.INTERNET,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE)

        val toApplyList = ArrayList<String>()
        for (perm in permissions) {
            if (PackageManager.PERMISSION_GRANTED != ContextCompat.checkSelfPermission(
                    this,
                    perm
                )
            ) {
                toApplyList.add(perm)
            }
        }
        val tmpList = arrayOfNulls<String>(toApplyList.size)
        if (!toApplyList.isEmpty()) {
            ActivityCompat.requestPermissions(this, toApplyList.toArray(tmpList), 123)
        }
    }

    /**
     * 初始化监听器。
     */
    private val mInitListener = InitListener { code: Int ->
        Log.d(TAG, "SpeechRecognizer init() code = $code")
        if (code != ErrorCode.SUCCESS) {
            showMsg("初始化失败，错误码：$code,请点击网址https://www.xfyun.cn/document/error-code查询解决方案")
        }
    }

    /**
     * 听写UI监听器
     */

    private val mRecognizerDialogListener: RecognizerDialogListener =
        object : RecognizerDialogListener {
            override fun onResult(results: RecognizerResult, isLast: Boolean) {
                printResult(results,isLast) //结果数据解析
            }
            /**
             * 识别回调错误.
             */
            override fun onError(error: SpeechError) {
                showMsg(error.getPlainDescription(true))
            }
        }

    /**
     * 提示消息
     * @param msg
     */
    private fun showMsg(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /**
     * 数据解析
     *
     * @param results
     */
    private fun printResult(results: RecognizerResult, islat: Boolean ) {
        val text: String = JsonParser.parseIatResult(results.resultString)
        var sn: String? = null
        // 读取json结果中的sn字段
        try {
            val resultJson = JSONObject(results.resultString)
            sn = resultJson.optString("sn")
        } catch (e: JSONException) {
            e.printStackTrace()
        }
        mIatResults[sn!!] = text
        val resultBuffer = StringBuffer()
        for (key in mIatResults.keys) {
            resultBuffer.append(mIatResults[key])
        }
        Log.d("Maino4","识别${resultBuffer}")
        var text1 : String  = resultBuffer.toString()
        //转化为小写字母.并切去除"."
        var text2 = text1.toLowerCase().split(".")[0]
        //过滤空格号，使用 replace 函数配合正则表达式：​通过将所有空白字符
        // （包括空格、制表符、换行符等）替换为空字符串来实现
        text2 = text2.replace("\\s".toRegex(),"")
        str2 = text2
        wordc2.text = translate2(text2)
        worde2.text = text2
        //根据读音结果处理
        addshow(text2)
    }
    fun addshow(str: String){
        Log.d("Maino4","$str")
        when(str){
           "rabbit" ->{
               //隐藏录音布局
               voicell.visibility = View.GONE
               voice.visibility = View.VISIBLE
               show3(word1,"models/rabbit.glb")
           }
            "football" -> {
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1, "models/football.glb")
            }
            "egg" -> {
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1, "models/egg.glb")
            }
            "bread" ->{
                //隐藏录音布局
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1,"models/bread.glb")
            }
            "basketball" -> {
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1, "models/basketball.glb")
            }
            "butterfly" -> {
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1, "models/butterfly.glb")
            }
            "flower" ->{
                //隐藏录音布局
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1,"models/flower.glb")
            }
            "camera" -> {
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1, "models/camera.glb")
            }
            "corn" -> {
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1, "models/corn.glb")
            }
            "hamburger" ->{
                //隐藏录音布局
                voicell.visibility = View.GONE
                voice.visibility = View.VISIBLE
                show3(word1,"models/hamburger.glb")
            }
        }
    }
    fun setParam() {
        // 清空参数
        mIat?.setParameter(SpeechConstant.PARAMS, null)
        // 设置听写引擎
        mIat?.setParameter(SpeechConstant.ENGINE_TYPE, mEngineType)
        // 设置返回结果格式
        mIat?.setParameter(SpeechConstant.RESULT_TYPE, resultType)
        if (language == "zh_cn") {
            val lag = mSharedPreferences!!.getString(
                "iat_language_preference",
                "mandarin"
            )
            Log.e(TAG, "language:$language") // 设置语言
            mIat?.setParameter(SpeechConstant.LANGUAGE, "zh_cn")
            // 设置语言区域
            mIat?.setParameter(SpeechConstant.ACCENT, lag)
        } else {
            mIat?.setParameter(SpeechConstant.LANGUAGE, language)
        }
        Log.e(TAG, "last language:" + mIat?.getParameter(SpeechConstant.LANGUAGE))

        //此处用于设置dialog中不显示错误码信息
        //mIat.setParameter("view_tips_plain","false");

        // 设置语音前端点:静音超时时间，即用户多长时间不说话则当做超时处理
        mIat?.setParameter(
            SpeechConstant.VAD_BOS,
            mSharedPreferences!!.getString("iat_vadbos_preference", "3000")
        )

        // 设置语音后端点:后端点静音检测时间，即用户停止说话多长时间内即认为不再输入， 自动停止录音
        mIat?.setParameter(
            SpeechConstant.VAD_EOS,
            mSharedPreferences!!.getString("iat_vadeos_preference", "1000")
        )

        // 设置标点符号,设置为"0"返回结果无标点,设置为"1"返回结果有标点
        mIat?.setParameter(
            SpeechConstant.ASR_PTT,
            mSharedPreferences!!.getString("iat_punc_preference", "1")
        )

        // 设置音频保存路径，保存音频格式支持pcm、wav，设置路径为sd卡请注意WRITE_EXTERNAL_STORAGE权限
        mIat?.setParameter(SpeechConstant.AUDIO_FORMAT, "wav")
        mIat?.setParameter(
            SpeechConstant.ASR_AUDIO_PATH,
            Environment.getExternalStorageDirectory().toString() + "/msc/iat.wav"
        )
    }
    override fun onDestroy() {
        super.onDestroy()
        if (null != mIat) {
            // 退出时释放连接
            mIat!!.cancel()
            mIat!!.destroy()

        }
    }

    fun recognizeClick(v: View?) {
        strokeManager.recognize()
    }

    fun clearClick(v: View?) {
        strokeManager.reset()
        val drawingView = findViewById<DrawingView>(R.id.drawing_view)
        drawingView.clear()
    }


    private class ModelLanguageContainer
    private constructor(private val label: String, val languageTag: String?) :
        Comparable<ModelLanguageContainer> {

        var downloaded: Boolean = false

        override fun toString(): String {
            return when {
                languageTag == null -> label
                downloaded -> "   [D] $label"
                else -> "   $label"
            }
        }

        override fun compareTo(other: ModelLanguageContainer): Int {
            return label.compareTo(other.label)
        }

        companion object {
            /** Populates and returns a real model identifier, with label and language tag. */
            fun createModelContainer(label: String, languageTag: String?): ModelLanguageContainer {
                // Offset the actual language labels for better readability
                return ModelLanguageContainer(label, languageTag)
            }

            /** Populates and returns a label only, without a language tag. */
            fun createLabelOnly(label: String): ModelLanguageContainer {
                return ModelLanguageContainer(label, null)
            }
        }
    }

    private fun buildModelContainer(
        modelIdentifier: DigitalInkRecognitionModelIdentifier,
        labelSuffix: String
    ): ModelLanguageContainer {
        val label = StringBuilder()
        label.append(Locale(modelIdentifier.languageSubtag).displayName)
        if (modelIdentifier.regionSubtag != null) {
            label.append(" (").append(modelIdentifier.regionSubtag).append(")")
        }
        if (modelIdentifier.scriptSubtag != null) {
            label.append(", ").append(modelIdentifier.scriptSubtag).append(" ").append(labelSuffix)
        }
        return ModelLanguageContainer.createModelContainer(
            label.toString(),
            modelIdentifier.languageTag
        )
    }

    override fun onDownloadedModelsChanged(downloadedLanguageTags: Set<String>) {

    }

    companion object {
        private const val TAG = "MLKDI.Activity"
        private val NON_TEXT_MODELS =
            ImmutableMap.of(
                "zxx-Zsym-x-autodraw",
                "Autodraw",
                "zxx-Zsye-x-emoji",
                "Emoji",
                "zxx-Zsym-x-shapes",
                "Shapes"
            )
        private const val GESTURE_EXTENSION = "-x-gesture"
    }
    //三个布局显示方法
    fun translate1(string: String) : String{
        var str = ""
        when(string){
            "street" -> str = "街道"
            "park" -> str = "公园"
            "lawn" -> str = "草坪"
            "school" -> str = "学校"
            "mountain" -> str = "高山"
            "club" -> str = "俱乐部"
            "room" -> str = "房间"
            "beach" -> str = "海滩"
            "balcony" -> str = "阳台"
            "gym" -> str = "体育馆"
        }
        return  str
    }
    fun player1(str: String){
        when (str) {
            "street" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.street
                    ) // 设置音频URL}
                startService(intent)
            }

            "park" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.park
                    ) // 设置音频URL}
               startService(intent)
            }

            "gym" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.gym
                    ) // 设置音频URL}
               startService(intent)
            }

            "lawn" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.lawn
                    ) // 设置音频URL}
                startService(intent)
            }
            "school" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.school
                    ) // 设置音频URL}
                startService(intent)
            }

            "mountain" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.mountain
                    ) // 设置音频URL}
                startService(intent)
            }

            "club" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.club
                    ) // 设置音频URL}
                startService(intent)
            }

            "room" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.room
                    ) // 设置音频URL}
                startService(intent)
            }
            "beach" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.beach
                    ) // 设置音频URL}
                startService(intent)
            }

            "balcony" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.balcony
                    ) // 设置音频URL}
                startService(intent)
            }
        }
    }
    fun translate2(string: String) : String{
        var str = ""
        when(string){
            "rabbit" -> str = "兔子"
            "football" -> str = "足球"
            "egg" -> str = "鸡蛋"
            "bread" -> str = "面包"
            "basketball" -> str = "篮球"
            "butterfly" -> str = "蝴蝶"
            "tomato" -> str = "西红柿"
            "camera" -> str = "照相机"
            "corn" -> str = "玉米"
            "hamburger" -> str = "汉堡包"
        }
        return  str
    }
    fun player2(str: String){
        when (str) {
            "rabbit" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.rabbit
                    ) // 设置音频URL}
                startService(intent)
            }

            "football" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.football
                    ) // 设置音频URL}
                startService(intent)
            }
            "egg" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.egg
                    ) // 设置音频URL}
                startService(intent)
            }

            "bread" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.bread
                    ) // 设置音频URL}
                startService(intent)
            }
            "basketball" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.basketball
                    ) // 设置音频URL}
                startService(intent)
            }

            "butterfly" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.butterfly
                    ) // 设置音频URL}
                startService(intent)
            }

            "flower" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.flower
                    ) // 设置音频URL}
                startService(intent)
            }

            "camera" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.camera
                    ) // 设置音频URL}
                startService(intent)
            }
            "corn" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.corn
                    ) // 设置音频URL}
                startService(intent)
            }

            "hamburger" -> {
                var intent =
                    Intent(this@ExploreActivity, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.hamburger
                    ) // 设置音频URL}
                startService(intent)
            }
        }
    }
    fun translate3(string: String) : String{
        var str = ""
        when(string){
            "chase" -> str = "追逐"
            "hatch" -> str = "孵化"
            "eat" -> str = "吃"
            "cook" -> str = "烹饪"
            "buy" -> str = "购买"
            "perform" -> str = "表演"
            "watch" -> str = "观看"
            "travel" -> str = "旅行"
            "explore" -> str = "探讨"
            "collect" -> str = "收集"
        }
        return  str
    }
    fun player3(str: String) {
        when (str) {
            "chase" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.chase
                    ) // 设置音频URL}
                startService(intent)
            }

            "hatch" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.hatch
                    ) // 设置音频URL}
                startService(intent)
            }

            "cook" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.cook
                    ) // 设置音频URL}
                startService(intent)
            }
            "buy" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.buy
                    ) // 设置音频URL}
                startService(intent)
            }

            "perform" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.perform
                    ) // 设置音频URL}
                startService(intent)
            }

            "watch" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.watch
                    ) // 设置音频URL}
                startService(intent)
            }
            "travel" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.travel
                    ) // 设置音频URL}
                startService(intent)
            }
            "eat" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.eat
                    ) // 设置音频URL}
                startService(intent)
            }

            "collect" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.collect
                    ) // 设置音频URL}
                startService(intent)
            }
            "discuss" -> {
                var intent =
                    Intent(this, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.discuss
                    ) // 设置音频URL}
                startService(intent)
            }
        }
    }
}