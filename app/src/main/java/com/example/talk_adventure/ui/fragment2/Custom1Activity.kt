package com.example.talk_adventure.ui.fragment2

import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Environment
import android.os.MemoryFile
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.util.Log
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.database.network.SimpleChatApi
import com.example.talk_adventure.ui.fragment1.JsonParser
import com.example.talk_adventure.ui.fragment2.CustomActivity.WordEntry
import com.example.talk_adventure.viewmodel.WordsModel
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.mlkit.samples.vision.digitalink.kotlin.StrokeManager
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
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Vector

class Custom1Activity : AppCompatActivity() , View.OnClickListener, AdapterView.OnItemSelectedListener {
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
    //
    lateinit var returnm : ImageButton
    lateinit var customword : TextView
    lateinit var next : TextView
    lateinit var erro : TextView
    lateinit var wordyb : TextView
    lateinit var customvc : ImageButton
    lateinit var mean :TextView
    lateinit var sentencee : TextView
    lateinit var sentencec : TextView
    var path = ""
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase
    lateinit var aivoice : ImageButton
    lateinit var worldbf : ImageButton
    lateinit var wordkx : ImageButton
    lateinit var ideatext : TextView
    // 获取 Application 级的 ViewModel
    lateinit var wordsModel: WordsModel
    var worldtext =""
    var word = ""
    //豆包chat
    //获取单词意思和例句
    private val apiKey = "Bearer 4f9405b0-8196-465c-94e2-c62d464c2d7d"
    private val url = "https://ark.cn-beijing.volces.com/api/v3/chat/completions"
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    //从api.dictionaryapi.dev获取音标和语音
    // 定义数据模型
// 定义数据模型
    data class Phonetic(
        @SerializedName("text") val text: String,
        @SerializedName("audio") val audio: String
    )

    data class WordEntry(
        @SerializedName("word") val word: String,
        @SerializedName("phonetic") val phonetic: String?,
        @SerializedName("phonetics") val phonetics: List<Phonetic>
    )
    private val client = OkHttpClient()
    private val gson = Gson()
    @SuppressLint("MissingInflatedId", "SuspiciousIndentation")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_custom1)
        //wordsModel1.updateData(word)
        //牛津3000数据库
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
        db = dbHepler.writableDatabase
        returnm = findViewById(R.id.returnmaina)
        customword = findViewById(R.id.customworld1)
        next = findViewById(R.id.nexts)
        erro = findViewById(R.id.erro)
        wordyb = findViewById(R.id.worldyb1)
        customvc = findViewById(R.id.customvc1)
        mean = findViewById(R.id.worldmean)
        sentencee = findViewById(R.id.worldlje)
        sentencec = findViewById(R.id.worldljc)
        aivoice = findViewById(R.id.aivoice)
        worldbf = findViewById(R.id.worldbf)
        wordkx = findViewById(R.id.wordkx)
        ideatext = findViewById(R.id.ideatext)
        wordsModel = (application as MyApplication).wordsModel

        var words = intent.getStringExtra("flag").toString()
        var flag  = words.split(".")[0]
        word = words.split(".").last()
        if (word==""){
            word = "outer"
        }
        if (flag == "false"){
         erro.visibility = View.GONE
            //保存不认识的单词
            db.execSQL("insert into progress(forget) values (?)", arrayOf("$word"))
        }
        customword.text =word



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
        //调用deepseek
        showtext(word)
        //语音合成
        aivoice.setOnClickListener{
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
        worldbf.setOnClickListener {
            if (mTts == null) {
                showTip("创建对象失败，请确认 libmsc.so 放置正确，且有调用 createUtility 进行初始化")
                return@setOnClickListener
            }
            // 开始合成
            setParam()
            Log.d("Main05", "点击了")
            val code = mTts?.startSpeaking(worldtext, mTtsListener) ?: ErrorCode.ERROR_LOGIN
            if (code != ErrorCode.SUCCESS) {
                showTip("语音合成失败,错误码: $code")
            }
        }
         wordkx.setOnClickListener {
             showtext1(word)
         }
        returnm.setOnClickListener{
            startActivity(Intent(this, MainActivity::class.java))
        }
        next.setOnClickListener{
            //记录认识的单词
            db.execSQL("insert into progress(remember) values (?)", arrayOf("$word"))
            startActivity(Intent(this,CustomActivity::class.java).putExtra("flag","true.$word"))
           wordsModel.updatanum()
            wordsModel.updateData(word)
            var a = wordsModel.num % 6
            when(a){
                0 ->db.execSQL("insert into characteristicpart(n) values(?)", arrayOf("$word"))
                1 ->db.execSQL("insert into characteristicpart(n) values(?)", arrayOf("$word"))
                2 ->db.execSQL("insert into characteristicpart(v) values(?)", arrayOf("$word"))
                3 ->db.execSQL("insert into characteristicpart(adj) values(?)", arrayOf("$word"))
                4 ->db.execSQL("insert into characteristicpart(adv) values(?)", arrayOf("$word"))
                5 ->db.execSQL("insert into characteristicpart(prep) values(?)", arrayOf("$word"))
            }
        }
        erro.setOnClickListener{
            if (flag == "true"){
                //保存不认识的单词
                db.execSQL("insert into progress(forget) values (?)", arrayOf("$word"))
            }
            startActivity(Intent(this,CustomActivity::class.java).putExtra("flag","false.$word"))
            wordsModel.updateData(word)
        }
        customvc.setOnClickListener{
            playAudio(path)
        }
        fetchWordData(word)
    }
    fun showtext (str: String) {
        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            val result = SimpleChatApi().getResponseSync("${str}单词的意思和例句，返回格式为 所有词性.释意 一个例句和其翻译,如: n. 种子；萌芽；起因；vt. 播种；结实；成熟；去…籽；vi. 播种 例句：She planted the seeds in the garden and hoped they would grow into beautiful flowers. 翻译：她把种子种在了花园里，希望它们能长成美丽的花朵。").toString()
             try {
                 var (means,eg,cn)  =parseData(result)
                 //去除最后一个字符
                 eg = eg.removeSuffix(".")
                 cn = cn.removeSuffix("。")
                 worldtext = eg+cn
                 runOnUiThread{
                     mean.text =means
                     sentencec.text = cn
                     sentencee.text = eg
                 }
             }catch (e:Exception){
              //   Toast.makeText(MyApplication.context,"单词格式问题",Toast.LENGTH_SHORT).show()
             }
            Log.d("Main55","$result")
        }
    }
    fun showtext1 (str: String)  {
        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            val result = SimpleChatApi().getResponseSync("根据${str}这个单词的翻译，写一个中文例句，返回格式 一个中文例句。").toString()
            try {
                runOnUiThread{
                   ideatext.text = result
                }
            }catch (e:Exception){
                //   Toast.makeText(MyApplication.context,"单词格式问题",Toast.LENGTH_SHORT).show()
            }
            Log.d("Main55","$result")
        }
    }
    //对返回数据进行处理
    //adj. 外面的；外部的；远离中心的
    //例句：The outer layer of the skin protects us from germs.
    // 翻译：皮肤的外层保护我们免受细菌侵害。
    data class Result(val a: String, val b: String, val c: String)
    fun parseData(str: String): Result {
        var data ="""
            $str
        """.trimIndent()
        // 合并多行条目为单个字符串
        val mergedEntries = mutableListOf<String>()
        val lines = data.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        var currentEntry = StringBuilder()

        for (line in lines) {
            when {
                // 检测词性开头（支持adj./n./vt./vi.等）
                line.matches(Regex("^[a-z]+\\..*")) -> {
                    if (currentEntry.isNotEmpty()) mergedEntries.add(currentEntry.toString())
                    currentEntry = StringBuilder(line)
                }
                else -> currentEntry.append(" ").append(line)
            }
        }
        if (currentEntry.isNotEmpty()) mergedEntries.add(currentEntry.toString())

        // 解析合并后的条目
        val definitions = mutableListOf<String>()
        var example = ""
        var translation = ""

        for (entry in mergedEntries) {
            val parts = entry.split(Regex("\\s*例句：|\\s*翻译："), 3)
            if (parts.size < 3) continue

            val (defPart, exPart, transPart) = parts.map { it.trim() }
            definitions.add(defPart.replace(Regex("\\s+"), " "))  // 合并多余空格

            if (example.isEmpty()) {
                example = exPart.replace(Regex("[.\\s]*$"), ".")  // 确保以句号结尾
                translation = transPart.replace(Regex("[。\\s]*$"), "。")
            }
        }

        return Result(
        a = definitions.joinToString(""),
        b = example,
        c = translation
    )
    }



    private fun fetchWordData(str: String) {
        var url = "https://api.dictionaryapi.dev/api/v2/entries/en/$str"
        val request = Request.Builder().url(url).build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.d("Maino6","请求失败: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                if (response.isSuccessful && response.body != null) {
                    val json = response.body!!.string()
                    //  val word = gson.fromJson(json, Word::class.java)
                    // 方法一：解析为数组
                    var results= extractPhoneticAndAudio(json)
                    var text =""
                    var audio = ""
                    for (result in results) {
                        text = result.first  // 获取音标
                        audio = result.second // 获取音频链接
                        if(text!=""&&audio!=""){
                            break
                        }
                    }
                    runOnUiThread {
                        wordyb.text = text
                        path = audio
                    }
                } else {
                   // runOnUiThread {
                    //    Toast.makeText(this@Custom1Activity, "请求不成功", Toast.LENGTH_SHORT).show()
                  //  }
                }
            }
        })
    }
    fun extractPhoneticAndAudio(jsonData: String): List<Pair<String, String>> {
        val gson = Gson()
        val wordEntries: List<com.example.talk_adventure.ui.fragment2.CustomActivity.WordEntry> = gson.fromJson(jsonData, Array<com.example.talk_adventure.ui.fragment2.CustomActivity.WordEntry>::class.java).toList()
        val results = mutableListOf<Pair<String, String>>()

        for (entry in wordEntries) {
            // 优先使用 phonetics 列表中的数据
            if (entry.phonetics.isNotEmpty()) {
                for (phonetic in entry.phonetics) {
                    results.add(Pair(phonetic.text, phonetic.audio))
                }
            } else if (entry.phonetic != null) {
                // 如果 phonetics 列表为空，使用顶层的 phonetic 字段
                results.add(Pair(entry.phonetic, ""))
            }
        }
        return results
    }
    fun playAudio(url: String) {
        // 确保使用完整的 URL，例如 "https://ssl.gstatic.com/dictionary/static/sounds/20200429/hello--_gb_1.mp3"
        val fullUrl = if (url.startsWith("//")) "https:$url" else url

        val mediaPlayer = MediaPlayer()
        mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC)
        try {
            mediaPlayer.setDataSource(fullUrl)
            // 异步准备，避免阻塞主线程
            mediaPlayer.prepareAsync()
        } catch (e: IOException) {
            e.printStackTrace()
            return
        }

        // 当准备好后开始播放
        mediaPlayer.setOnPreparedListener { mp ->
            mp.start()
        }

        // 播放完成后释放资源
        mediaPlayer.setOnCompletionListener { mp ->
            mp.release()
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
        startActivity(Intent(this,CardsActivity::class.java)
            .putExtra("chinese","$text2.$word"))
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
            mSharedPreferences!!.getString("iat_vadeos_preference", "4000")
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