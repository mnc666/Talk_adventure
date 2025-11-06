package com.example.talk_adventure.ui.fragment1

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.os.Bundle
import android.os.MemoryFile
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.airbnb.lottie.LottieAnimationView
import com.bumptech.glide.Glide
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.R
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.database.network.Sign
import com.example.talk_adventure.database.network.SimpleChatApi
import com.iflytek.cloud.ErrorCode
import com.iflytek.cloud.InitListener
import com.iflytek.cloud.SpeechConstant
import com.iflytek.cloud.SpeechError
import com.iflytek.cloud.SpeechEvent
import com.iflytek.cloud.SpeechSynthesizer
import com.iflytek.cloud.SynthesizerListener
import com.iflytek.cloud.msc.util.FileUtil
import com.iflytek.cloud.msc.util.log.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONException
import org.json.JSONObject
import java.util.Date
import java.util.Vector

class CustomCardActivity : AppCompatActivity() , View.OnClickListener, AdapterView.OnItemSelectedListener {
    //讯飞语音播报
    // 语速、音调、音量初始值
    private var speedValue: String = "50"
    private var pitchValue: String = "50"
    private var volumeValue: String = "50"
    private val TAG = "CustomCardActivity"
    // 语音合成对象
    private var mTts: SpeechSynthesizer? = null

    // 默认发音人
    private var voicer = "x4_lingxiaoyu_emo"

    // 引擎类型
    private var mEngineType: String = SpeechConstant.TYPE_CLOUD

    // 播放的文字
    private var text: String ="On the edge of the small town, there was a deserted garden. "



    // 保存音频数据
    private var container: Vector<ByteArray> = Vector()

    // 内存文件
    private var memoryFile: MemoryFile? = null

    @Volatile
    private var mTotalSize: Long = 0
    //
    lateinit var imageView: ImageView
    lateinit var texte : TextView
    lateinit var textc : TextView
    lateinit var pass : ImageButton
    lateinit var rebuild : ImageButton
    lateinit var wordvc : ImageButton
    var wordtext = ""
    //豆包chat
    private val apiKey = ""
    private val url = "https://ark.cn-beijing.volces.com/api/v3/chat/completions"
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    //豆包文生图
    // 火山官网密钥信息, 注意sk结尾有==
    val AccessKeyID = ""
    val SecretAccessKey = ""

    // 请求域名
    val endpoint = "visual.volcengineapi.com"
    val path = "/" // 路径，不包含 Query// 请求接口信息
    val service = "cv"
    val region = "cn-north-1"
    val schema = "https"
    val sign = Sign(region, service, schema, endpoint, path, AccessKeyID, SecretAccessKey)
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase

    // 参考接口文档Query参数
    val action = "CVProcess"
    val version = "2022-08-31"
    var jsonBody: String? = null
    val date  = Date()
    //记录生成中文意思
    var wordstext = ""
    var imagpath = ""
    var chinesetext = ""
    var englishtext = ""
    var flag = false
    // 定义回调接口
    interface TaskCallback {
        fun onResult()
    }
    var task : TaskCallback ?=null
    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_custom_card)
        imageView = findViewById(R.id.imageviews)
        textc = findViewById(R.id.textc)
        texte = findViewById(R.id.texte)
        pass = findViewById(R.id.next)
        rebuild = findViewById(R.id.rebuild)
        wordvc = findViewById(R.id.wordvc)
        wordtext = intent.getStringExtra("words").toString()
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
        db = dbHepler.writableDatabase
        // 请求权限
        requestPermissions()
        // 初始化合成对象
        mTts = SpeechSynthesizer.createSynthesizer(this, mTtsInitListener)
        //重新生成
        rebuild.setOnClickListener {
            showtext()
        }
        wordvc.setOnClickListener {
            if (mTts == null) {
                showTip("创建对象失败，请确认 libmsc.so 放置正确，且有调用 createUtility 进行初始化")
                return@setOnClickListener
            }
            // 开始合成
            setParam()
            Log.d("Main05", "点击了")
            val code = mTts?.startSpeaking(text, mTtsListener) ?: ErrorCode.ERROR_LOGIN
            if (code != ErrorCode.SUCCESS) {
                showTip("语音合成失败,错误码: $code")
            }
        }
        pass.setOnClickListener{
            showCardDialog(wordtext,imagpath,chinesetext,englishtext)
        }
        //连词成句
        showtext()
        Log.d("Maino4","$wordtext")
    }

    fun showtext () {
        //网络加载
        showDialog()
        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            //用delicate,efficient,idle,impact,provoke，组成一个句子
            //她打扮的太漂亮了，引起了我的注意，翻译成英文，包含单词provoke
            val result = SimpleChatApi().getResponseSync("用${wordtext},组成一个句子,返回格式 英文.翻译。").toString()
            //使用正则表达式，提取英文部分和中文部分
            var englishRegex = Regex("[\\x20-\\x7E]+")
            var chineseRegex = Regex("[\\u4e00-\\u9fa5]+")
            var stre = englishRegex.findAll(result).joinToString("") {it.value}.trim()
            var strc = chineseRegex.findAll(result).joinToString("") {it.value}.trim()
            //记录播放的英语内容
            text = stre
            wordstext = strc
            chinesetext = strc
            englishtext =stre
            withContext(Dispatchers.Main) {
                textc.text = strc ?: "请求失败"
                texte.text = stre ?: "请求失败"
                //文生图
                showimage()
            }
        }
    }


    fun showimage (){
        try {
            // 构建嵌套的logo_info对象
            val logoInfo = JSONObject()
            logoInfo.put("add_logo", false)
            logoInfo.put("position", 0)
            logoInfo.put("language", 0)
            logoInfo.put("opacity", 0.3)
            logoInfo.put("logo_text_content", "这里是明水印内容")
            // 构建主JSON
            val mainJson = JSONObject()
            mainJson.put("req_key", "high_aes_general_v21_L")
            mainJson.put("prompt", "$englishtext")
            mainJson.put("model_version", "general_v2.1_L")
            mainJson.put("req_schedule_conf", "general_v20_9B_pe")
            mainJson.put("llm_seed", -1)
            mainJson.put("seed", -1)
            mainJson.put("scale", 3.5)
            mainJson.put("ddim_steps", 25)
            //1:1：512*512
            //4:3：512*384
            //3:4：384*512
            //3:2：512*341
            //2:3：341*512
            //16:9：512*288
            //9:16：288*512
            mainJson.put("width", 384)
            mainJson.put("height", 512)
            mainJson.put("use_pre_llm", true)
            mainJson.put("use_sr", true)
            mainJson.put("sr_seed", -1)
            mainJson.put("sr_strength", 0.4)
            mainJson.put("sr_scale", 3.5)
            mainJson.put("sr_steps", 20)
            mainJson.put("is_only_sr", false)
            mainJson.put("return_url", true)
            mainJson.put("logo_info", logoInfo)
            jsonBody = mainJson.toString()
        } catch (e: JSONException) {
            e.printStackTrace()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            sign.doRequest(
                "POST",
                HashMap(),
                jsonBody!!.toByteArray(),
                date,
                action,
                version
            )
        }
        //监听获取网络图片
        sign.onimagelistener = object : Sign.OnimageListener{
            override fun onCheckps( url: String) {
                imagpath = url
                //切换主线程更新ui
                runOnUiThread {
                    Glide.with(this@CustomCardActivity)
                        .load(url)
                        .placeholder(R.drawable.loadtest)//加载过程中的图片
                        .error(R.drawable.failload)//加载失败的图片
                        .into(imageView)
                }
                task?.onResult()
            }
        }
    }
    //加载弹窗
    private fun showDialog() {
        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog2, null)
        dialog.setContentView(dialogView)

        // 设置弹窗属性
        dialog.setCancelable(false) // 点击外部是否关闭
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        // 获取视图中的控件并设置功能
        val dialogTitle: TextView = dialogView.findViewById(R.id.dialogtext)
        val dialogimage: ImageView = dialogView.findViewById(R.id.dialogimage)
        dialogTitle.text = "AI创作中，请稍等..."
        Glide.with(this).load(R.drawable.going).into(dialogimage)

        //回调监听
        task =  object : TaskCallback {
            override fun onResult() {
                dialog.dismiss()
            }
        }
        dialog.show()
    }
    //提示框
    @SuppressLint("MissingInflatedId")
    private fun showCardDialog(text:String, imagpath : String, chinese: String, english: String) {
        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog5, null)
        dialog.setContentView(dialogView)

        // 设置弹窗属性
        dialog.setCancelable(false) // 点击外部是否关闭
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        // 获取视图中的控件并设置功能
        val dialogtext: TextView = dialogView.findViewById(R.id.assoicatetextc)
        val dialogenglinsh : TextView = dialogView.findViewById(R.id.assoicatetexte)
        val imageView : ImageView = dialogView.findViewById(R.id.assoicateimg)
        val translate : TextView = dialogView.findViewById(R.id.translate)
        val lottieview: LottieAnimationView = dialogView.findViewById(R.id.celebrate)


        dialogtext.text = chinese
        dialogenglinsh.text = english
        //用图片缓存路径，更新对应的图片
        Glide.with(this)
            .load(imagpath)
            .onlyRetrieveFromCache(true)
            .placeholder(R.drawable.loadtest)
            .error(R.drawable.failload)
            .into(imageView)
       dialogtext.visibility = View.GONE


        translate.setOnClickListener{
            flag = !flag
            if (flag){
               dialogtext.visibility = View.VISIBLE
            }else{
                dialogtext.visibility = View.GONE
            }
        }
        lottieview.setAnimation(R.raw.celebration)
        lottieview.playAnimation()
        lottieview.setOnClickListener {
            // 关闭弹窗
            dialog.dismiss()
            startActivity(Intent(this,MainActivity::class.java))
            //存储数据
            db.execSQL("insert into explorebook (names,path,english,chinese) values(?,?,?,?)",
                arrayOf(text,imagpath,english,chinese)
            )
            Toast.makeText(this,"收藏成功！",Toast.LENGTH_SHORT).show()

        }
        // 显示 Dialog

        dialog.show()
    }
    /**
     * 请求权限
     */
    private fun requestPermissions() {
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
    /* 合成初始化监听
    */
    private val mTtsInitListener = InitListener { code ->
        Log.i(TAG, "InitListener init() code = $code")
        if (code != ErrorCode.SUCCESS) {
            showTip("初始化失败,错误码：$code")
        } else {
            showTip("初始化成功")
        }
    }

    /**
     * Toast 提示
     */
    private fun showTip(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /**
     * 参数设置
     */
    private fun setParam() {
        mTts?.setParameter(SpeechConstant.PARAMS, null)
        if (mEngineType == SpeechConstant.TYPE_CLOUD) {
            mTts?.setParameter(SpeechConstant.ENGINE_TYPE, SpeechConstant.TYPE_CLOUD)
            // 支持实时音频返回，仅在 synthesizeToUri 条件下支持
            mTts?.setParameter(SpeechConstant.TTS_DATA_NOTIFY, "1")
            // 设置在线合成发音人
            mTts?.setParameter(SpeechConstant.VOICE_NAME, voicer)
            // 设置音调
            mTts?.setParameter(SpeechConstant.PITCH, pitchValue)
            // 设置音量
            mTts?.setParameter(SpeechConstant.VOLUME, volumeValue)
        } else {
            mTts?.setParameter(SpeechConstant.ENGINE_TYPE, SpeechConstant.TYPE_LOCAL)
            mTts?.setParameter(SpeechConstant.VOICE_NAME, "")
        }
        // 设置播放合成音频打断音乐播放，默认为 true
        mTts?.setParameter(SpeechConstant.KEY_REQUEST_FOCUS, "false")
        // 设置音频保存路径，保存音频格式支持 pcm、wav
        mTts?.setParameter(SpeechConstant.AUDIO_FORMAT, "pcm")
        mTts?.setParameter(
            SpeechConstant.TTS_AUDIO_PATH,
            "${getExternalFilesDir(null)}/msc/tts.pcm"
        )
    }
    override fun onClick(v: View?) {

    }
    /**
     * 合成回调监听
     */
    private val mTtsListener = object : SynthesizerListener {
        // 开始播放
        override fun onSpeakBegin() {
            Log.i(TAG, "开始播放")
        }

        // 暂停播放
        override fun onSpeakPaused() {
            Log.i(TAG, "暂停播放")
        }

        // 继续播放
        override fun onSpeakResumed() {
            Log.i(TAG, "继续播放")
        }

        // 合成进度
        override fun onBufferProgress(percent: Int, beginPos: Int, endPos: Int, info: String?) {
            Log.i(TAG, "合成进度：$percent%")
        }

        // 播放进度
        override fun onSpeakProgress(percent: Int, beginPos: Int, endPos: Int) {
            Log.i(TAG, "播放进度：$percent%")
            val style = SpannableStringBuilder(text)
            style.setSpan(BackgroundColorSpan(Color.RED), beginPos, endPos, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        // 播放完成
        override fun onCompleted(error: SpeechError?) {
            if (error == null) {
                Log.i(TAG, "播放完成, ${container.size}")
                DebugLog.LogD("播放完成, ${container.size}")
                // 本地方法，用于写入音频数据到文件
                fun writeToFile(data: ByteArray) {
                    if (data.isEmpty()) return
                    try {
                        if (memoryFile == null) {
                            Log.i(TAG, "memoryFile is null")
                            val mFilepath = "${getExternalFilesDir(null)}/1.pcm"
                            memoryFile = MemoryFile(mFilepath, 1920000)
                            memoryFile?.allowPurging(false)
                        }
                        memoryFile?.writeBytes(data, 0, mTotalSize.toInt(), data.size)
                        mTotalSize += data.size
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                // 将所有数据写入文件
                for (buf in container) {
                    writeToFile(buf)
                }
                FileUtil.saveFile(memoryFile, mTotalSize, "${getExternalFilesDir(null)}/1.pcm")
            } else {
                showTip(error.errorDescription)
            }
        }

        // 事件回调
        override fun onEvent(eventType: Int, arg1: Int, arg2: Int, obj: Bundle?) {
            // 获取与云端的会话 id
            if (eventType == SpeechEvent.EVENT_SESSION_ID) {
                val sid = obj?.getString(SpeechEvent.KEY_EVENT_SESSION_ID)
                Log.i(TAG, "session id = $sid")
            }
            // 当设置 SpeechConstant.TTS_DATA_NOTIFY 为 1 时，抛出 buf 数据
            if (eventType == SpeechEvent.EVENT_TTS_BUFFER) {
                val buf = obj?.getByteArray(SpeechEvent.KEY_EVENT_TTS_BUFFER)
                buf?.let {
                    Log.i(TAG, "buf is = ${it.size}")
                    container.add(it)
                }
            }
        }
    }
    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
    }
    override fun onNothingSelected(parent: AdapterView<*>?) {}

}
