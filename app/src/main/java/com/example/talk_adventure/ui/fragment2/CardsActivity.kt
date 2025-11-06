package com.example.talk_adventure.ui.fragment2

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Environment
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
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.database.network.Sign
import com.example.talk_adventure.database.network.SimpleChatApi
import com.example.talk_adventure.ui.fragment1.JsonParser
import com.example.talk_adventure.viewmodel.WordsModel
import com.iflytek.cloud.ErrorCode
import com.iflytek.cloud.InitListener
import com.iflytek.cloud.RecognizerResult
import com.iflytek.cloud.SpeechConstant
import com.iflytek.cloud.SpeechError
import com.iflytek.cloud.SpeechEvent
import com.iflytek.cloud.SpeechRecognizer
import com.iflytek.cloud.SpeechSynthesizer
import com.iflytek.cloud.SynthesizerListener
import com.iflytek.cloud.msc.util.FileUtil
import com.iflytek.cloud.msc.util.log.DebugLog
import com.iflytek.cloud.ui.RecognizerDialog
import com.iflytek.cloud.ui.RecognizerDialogListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONException
import org.json.JSONObject
import java.util.Date
import java.util.Vector

class CardsActivity : AppCompatActivity() ,View.OnClickListener, AdapterView.OnItemSelectedListener{
    //讯飞语音听写
    private lateinit var  mIat : SpeechRecognizer;// 语音听写对象
    private lateinit var mIatDialog : RecognizerDialog;// 语音听写UI

    // 用HashMap存储听写结果
    private var  mIatResults = HashMap<String, String>()

    private lateinit var  mSharedPreferences : SharedPreferences;//缓存

    private var language = "zh_cn";//识别语言英语

    private var resultType = "json";//结果内容数据格式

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
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase
    //豆包chat
    //获取单词意思和例句
    private val apiKey = "d"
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


    // 参考接口文档Query参数
    val action = "CVProcess"
    val version = "2022-08-31"
    var jsonBody: String? = null
    val date  = Date()
    //记录生成中文意思
    lateinit var test11: ImageButton
    lateinit var test22: ImageButton
    lateinit var test33: ImageButton
    lateinit var return2: ImageButton
    lateinit var imageworld: ImageView
    lateinit var cardworld : TextView
    lateinit var save : ImageButton
    var texte = ""
    var textc = ""
    lateinit var option1 : TextView
    lateinit var option2 : TextView
    lateinit var option3 : TextView
    //pop下拉框
    // 获取显示下拉框的锚点视图
   lateinit var anchorView11 :TextView
  lateinit var  popupWindow : PopupWindow
    var urlpath =""
    var flag1 = false

    // 定义回调接口
    interface TaskCallback {
        fun onResult()
    }
    var task : TaskCallback ?=null




    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_cards)
        test11 = findViewById(R.id.test11)
        test22 = findViewById(R.id.test22)
        test33 = findViewById(R.id.test33)
        return2 = findViewById(R.id.retrun2)
        imageworld = findViewById(R.id.imageword)
        cardworld = findViewById(R.id.cardworld)
        save =  findViewById(R.id.save)
        textc = intent.getStringExtra("chinese").toString()
        texte = textc.split(".").last()
        cardworld.text  = texte
         textc = textc.split(".")[0]
        return2.setOnClickListener {
            startActivity(Intent(this,Custom1Activity::class.java).putExtra("flag",".$texte"))
        }
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
        db = dbHepler.writableDatabase

        //popview弹窗
        anchorView11 = findViewById<TextView>(R.id.spinner11)
        // 加载自定义的下拉菜单布局
        val popupView: View = LayoutInflater.from(this).inflate(R.layout.popup1, null)
        // 创建 PopupWindow
        popupWindow = PopupWindow(popupView,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT, true)
        //调用deepseek
        showtext()
        popupWindow.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)) // 必须设置背景（即使透明）
            isOutsideTouchable = false // 禁止点击外部关闭
            isFocusable = true // 关键！确保获得焦点
            //     width = LinearLayout.LayoutParams.MATCH_PARENT // 推荐 MATCH_PARENT 防止事件穿透
            //     height = LinearLayout.LayoutParams.MATCH_PARENT
        }


        // 设置每个文本项的点击事件
         option1 = popupView.findViewById(R.id.item1)
         option3 = popupView.findViewById(R.id.item2)
        option2 = popupView.findViewById(R.id.imageitem)
        option1.setOnClickListener {
            popupWindow.dismiss();
        }
        option2.setOnClickListener {
            flag1 =!flag1
            if (flag1){
               // option2.setImageResource(R.drawable.nextzw)
                option3.visibility = View.VISIBLE
            }else{
               // option2.setImageResource(R.drawable.down)
                option3.visibility = View.GONE
            }
        }
        option3.setOnClickListener{
            popupWindow.dismiss();
        }

        // 点击锚点视图弹出 PopupWindow
        anchorView11.setOnClickListener {
            option3.text = textc
            option1.text =text
            popupWindow.showAsDropDown(anchorView11)
        };

        // 使用SpeechRecognizer对象，可根据回调消息自定义界面；
        mIat = SpeechRecognizer.createRecognizer(this, mInitListener)
        // 使用UI听写功能，请根据sdk文件目录下的notice.txt,放置布局文件和图片资源
        mIatDialog = RecognizerDialog(this, mInitListener)
        mSharedPreferences = getSharedPreferences(
            "art",
            MODE_PRIVATE
        )
        // 请求权限
        requestPermissions()
        // 初始化合成对象
        mTts = SpeechSynthesizer.createSynthesizer(this, mTtsInitListener)
        test11.setOnClickListener {
            //文生图
            showimage()
            //加载弹窗
            showDialog()
        }
        test22.setOnClickListener {
            //开启语音识别
            if (null == mIat) {
                // 创建单例失败，与 21001 错误为同样原因，参考 http://bbs.xfyun.cn/forum.php?mod=viewthread&tid=9688
                showMsg("创建对象失败，请确认 libmsc.so 放置正确，且有调用 createUtility 进行初始化")
                return@setOnClickListener
            }
            mIatResults.clear() //清除数据
            setParamtx() // 设置参数
            mIatDialog!!.setListener(mRecognizerDialogListener) //设置监听
            mIatDialog!!.show() // 显示对话框
        }
        test33.setOnClickListener {
            if (mTts == null) {
                showTip("创建对象失败，请确认 libmsc.so 放置正确，且有调用 createUtility 进行初始化")
                return@setOnClickListener
            }
            // 开始合成
            setParam()
            Log.d("Main05", "点击了")
            val code = mTts?.startSpeaking(text+textc, mTtsListener) ?: ErrorCode.ERROR_LOGIN
            if (code != ErrorCode.SUCCESS) {
                showTip("语音合成失败,错误码: $code")
            }
        }
        //保存
        save.setOnClickListener {
            db.execSQL("insert into card (name,chinese,english,path) values(?,?,?,?)",
                arrayOf(texte,textc,text,urlpath)
            )
            Toast.makeText(this,"保存成功！",Toast.LENGTH_SHORT).show()
        }
    }
    override fun onResume() {
        super.onResume()
        // 此时 Activity 已经处于运行状态，可以安全显示窗口
        //post延迟，准备好在展示 展示
        option3.text= "   "
        option1.text = "   "
        anchorView11.post {
            if (!isFinishing && !isDestroyed) { // 检查 Activity 状态
                popupWindow.showAsDropDown(anchorView11)
            }
        }
    }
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
    fun showtext () {
        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            //用delicate,efficient,idle,impact,provoke，组成一个句子
            //她打扮的太漂亮了，引起了我的注意，翻译成英文，包含单词provoke
            val result = SimpleChatApi().getResponseSync("${textc},翻译成英文，包含单词${texte}").toString()
            //使用正则表达式，提取英文部分和中文部分
            var englishRegex = Regex("[\\x20-\\x7E]+")
            var stre = englishRegex.findAll(result).joinToString("") {it.value}.trim()
            //记录播放的英语内容
            text = stre
            runOnUiThread {
                //显示视图
                option3.text= textc ?: "请求失败"
                option1.text = stre ?: "请求失败"
            }
         //   withContext(Dispatchers.Main) {
          //  }
        }
    }


    fun showimage (){
        //构建请求体和发送网络请求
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
            mainJson.put("prompt", "$textc")
            mainJson.put("model_version", "general_v2.1_L")
            mainJson.put("req_schedule_conf", "general_v20_9B_pe")
            mainJson.put("llm_seed", -1)
            mainJson.put("seed", -1)
            mainJson.put("scale", 3.5)
            mainJson.put("ddim_steps", 25)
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
       //协程发送网络请求，避免UI卡顿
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
                urlpath = url
                //切换主线程更新ui
                runOnUiThread {
                    Glide.with(this@CardsActivity)
                        .load(url)
                        .placeholder(R.drawable.loadtest)//加载过程中的图片
                        .error(R.drawable.failload)//加载失败的图片
                        .into(imageworld)
                }
                //回调接口，取消弹窗
                task?.onResult()

            }
        }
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

    //语音听写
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
        textc = text2
        popupWindow.showAsDropDown(anchorView11)
        //调用deepseek和文生图
        showtext()
    }

    fun setParamtx() {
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
            mSharedPreferences!!.getString("iat_vadeos_preference", "5000")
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

}