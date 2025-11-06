package com.example.talk_adventure.ui.fragment3

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.icu.text.SimpleDateFormat
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.airbnb.lottie.LottieAnimationView
import com.bumptech.glide.Glide
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.database.network.SimpleChatApi
import com.example.talk_adventure.ui.fragment1.JsonParser
import com.example.talk_adventure.ui.fragment2.CardsActivity
import com.hitomi.cmlibrary.CircleMenu
import com.hitomi.cmlibrary.OnMenuSelectedListener
import com.hitomi.cmlibrary.OnMenuStatusChangeListener
import com.iflytek.cloud.ErrorCode
import com.iflytek.cloud.InitListener
import com.iflytek.cloud.RecognizerResult
import com.iflytek.cloud.SpeechConstant
import com.iflytek.cloud.SpeechError
import com.iflytek.cloud.SpeechRecognizer
import com.iflytek.cloud.ui.RecognizerDialog
import com.iflytek.cloud.ui.RecognizerDialogListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Date
import java.util.Locale

class SelectActivity : AppCompatActivity() {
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
    private val TAG = "SelectActivity"
    // 引擎类型
    private var mEngineType: String = SpeechConstant.TYPE_CLOUD
    private companion object {
        private const val CAMERA_PERMISSION_REQUEST_CODE = 1
    }
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase
    lateinit var image :ImageView
    lateinit var makeimage : ImageButton
    lateinit var maketextc : TextView
    lateinit var maketexte : TextView
    lateinit var voice :ImageButton
    lateinit var ok : ImageButton
    lateinit var selectsearch : ImageButton
    lateinit var worde:TextView
    lateinit var wordc:TextView
    var e =""
    var c = ""
    //记录查询的单词和存储单词
    var word = ""
    lateinit var imagepath: Bitmap
    var imagept = ""
    var flag = false
    var voiceText = ""
    val takephoto = 1
    lateinit var imageuri : Uri
    lateinit var outputImage : File
    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_select)
        image = findViewById(R.id.makeimages)
        makeimage = findViewById(R.id.makefromlifes)
        maketextc = findViewById(R.id.maketextcs)
        maketexte = findViewById(R.id.maketextes)
       voice= findViewById(R.id.selectvoice)
        selectsearch = findViewById(R.id.selectsearch)
        ok = findViewById(R.id.see)
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
        db = dbHepler.writableDatabase
        maketextc.text = c
        maketexte.text = e


        init()
        // 使用SpeechRecognizer对象，可根据回调消息自定义界面；
        mIat = SpeechRecognizer.createRecognizer(this, mInitListener)
        // 使用UI听写功能，请根据sdk文件目录下的notice.txt,放置布局文件和图片资源
        mIatDialog = RecognizerDialog(this, mInitListener)
        mSharedPreferences = getSharedPreferences(
            "art",
            MODE_PRIVATE
        )

        requestPermissions()
        ok.setOnClickListener {
            showCardDialog(imagept,c,e)
        }
        makeimage.setOnClickListener {
            //创建File 对象，用于存储拍照后的对象
            val timestamp = System.currentTimeMillis()
            outputImage = File(externalCacheDir , "output_image$timestamp.png")
            //只执行一次

            /*
            if (outputImage.exists()){
                outputImage.delete()
            }
            outputImage.createNewFile()
             */
            imageuri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N){
                FileProvider.getUriForFile(this,
                    "com.example.talk_adventure.fileprovider",outputImage)
            }else{
                Uri.fromFile(outputImage)
            }
            //启动照相机
            val intent = Intent("android.media.action.IMAGE_CAPTURE")
            intent.putExtra(MediaStore.EXTRA_OUTPUT,imageuri)
            startActivityForResult(intent,takephoto)
        }
        voice.setOnClickListener {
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
        selectsearch.setOnClickListener {
            showCustomDialog()
        }
    }
    //单词卡片
    @SuppressLint("MissingInflatedId")
    private fun showCustomDialog() {

        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog3, null)
        dialog.setContentView(dialogView)

        // 设置弹窗属性
        dialog.setCancelable(false) // 点击外部是否关闭
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        // 获取Dialog的Window对象
        val window = dialog.window

// 获取当前的 Window attributes
        val params = window?.attributes

// 设置最大宽度（例如：800px）
        params?.width = 1000
        // 获取视图中的控件并设置功能
        val image : ImageButton = dialogView.findViewById(R.id.searchwords)
        val close1 : ImageButton = dialogView.findViewById(R.id.close1)
        worde  = dialogView.findViewById(R.id.searchtexte)
        wordc  = dialogView.findViewById(R.id.searchtextc)
        val textc: EditText = dialogView.findViewById(R.id.searchcc)

        var circleMenu : CircleMenu = dialogView.findViewById(R.id.circleMenus)
        circleMenu.setMainMenu(Color.parseColor("#FFFFFF"), R.drawable.add, R.drawable.close)
            .addSubMenu(Color.parseColor("#ffccbc"), R.drawable.n1)
            .addSubMenu(Color.parseColor("#b3e5fc"), R.drawable.v1)
            .addSubMenu(Color.parseColor("#dcedc8"),R.drawable.adv1)
            .addSubMenu(Color.parseColor("#d1c4e9"), R.drawable.prep1)
            .addSubMenu(Color.parseColor("#ffcdd2"), R.drawable.adj1)
            .addSubMenu(Color.parseColor("#ffeb3b"), R.drawable.conj1)
            .addSubMenu(Color.parseColor("#ff9800"), R.drawable.pron1)
            .setOnMenuStatusChangeListener(object : OnMenuStatusChangeListener {
                override fun onMenuOpened() {
                }
                override fun onMenuClosed() {
                }
            })
            .setOnMenuSelectedListener(OnMenuSelectedListener { index ->
                when (index) {
                    0 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                           try {
                               db.execSQL("insert into characteristicpart(n) values(?)", arrayOf("$word"))
                               Toast.makeText(this@SelectActivity,"已经存入名词词库",Toast.LENGTH_SHORT).show()
                           }catch (e:Exception){
                               e.printStackTrace()
                           }
                        }
                    }

                    1 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            try {
                                db.execSQL("insert into characteristicpart(v) values(?)", arrayOf("$word"))
                                Toast.makeText(this@SelectActivity,"已经存入动词词库",Toast.LENGTH_SHORT).show()
                            }catch (e:Exception){
                                e.printStackTrace()
                            }

                        }

                    }

                    2 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            try {
                                db.execSQL("insert into characteristicpart(adv) values(?)", arrayOf("$word"))
                                Toast.makeText(this@SelectActivity,"已经存入副词词库",Toast.LENGTH_SHORT).show()
                            }catch (e:Exception){
                                e.printStackTrace()
                            }
                        }
                    }

                    3 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            try {
                                db.execSQL("insert into characteristicpart(prep) values(?)", arrayOf("$word"))
                                Toast.makeText(this@SelectActivity,"已经存入介词词库",Toast.LENGTH_SHORT).show()
                            }catch (e:Exception){
                                e.printStackTrace()
                            }

                        }
                    }

                    4 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            try {
                                db.execSQL("insert into characteristicpart(adj) values(?)", arrayOf("$word"))
                                Toast.makeText(this@SelectActivity,"已经存入形容词词库",Toast.LENGTH_SHORT).show()
                            }catch (e:Exception){
                                e.printStackTrace()
                            }

                        }
                    }
                    5 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            try {
                                db.execSQL("insert into characteristicpart(conj) values(?)", arrayOf("$word"))
                                Toast.makeText(this@SelectActivity,"已经存入连词词库",Toast.LENGTH_SHORT).show()
                            }catch (e:Exception){
                                e.printStackTrace()
                            }

                        }
                    }
                    6 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            try {
                                db.execSQL("insert into characteristicpart(pron) values(?)", arrayOf("$word"))
                                Toast.makeText(this@SelectActivity,"已经存入代词词库",Toast.LENGTH_SHORT).show()
                            }catch (e:Exception){
                                e.printStackTrace()
                            }
                        }
                    }
                }
            })
        image.setOnClickListener {
            //点击时获取最新文本，进行查询
            var text = textc.text.toString()
            showtext1(text)
        }
        close1.setOnClickListener{
            dialog.dismiss()
        }
        // 显示 Dialog
        dialog.show()
    }
    @SuppressLint("SuspiciousIndentation")
    fun showtext1 ( string: String) {
        var textquest = "对${string} 进行翻译,返回格式 英文*n.中文;v.中文;adj.中文等"
        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            //用delicate,efficient,idle,impact,provoke，组成一个句子
            //她打扮的太漂亮了，引起了我的注意，翻译成英文，包含单词provoke
            val result = SimpleChatApi().getResponseSync("$textquest").toString()
                withContext(Dispatchers.Main) {
                 var a = result.split("*") [0]
                    if (a=="英文") {
                        a = "$string"
                    }
                    worde.text = a
                   wordc.text = result.split("*").last()
                    word = a
            }
        }
    }
    fun init(){
        //请求相机权限
        if (ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(android.Manifest.permission.CAMERA),
                CAMERA_PERMISSION_REQUEST_CODE
            )
        }
    }
    //语音权限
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
    @SuppressLint("SuspiciousIndentation")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when(requestCode){
            takephoto->
                if (resultCode == Activity.RESULT_OK){
                    //将拍摄照片显示出来
                    val bitmap = BitmapFactory.decodeStream(
                        contentResolver.openInputStream(imageuri))
                    imagept = imageuri.toString()
                    var a = rotateIfRequired(bitmap)
                  //  image.setImageBitmap(rotateIfRequired(bitmap))
                    Glide.with(this).load(imagept).into(image)
                  // imagepath = a
                    // Log.d("Maino44","都不敢_$a")
                }
        }
    }
    private fun rotateIfRequired(bitmap: Bitmap): Bitmap {
        val exif = ExifInterface(outputImage.path)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL)
        return when(orientation){
            ExifInterface.ORIENTATION_ROTATE_90-> rotateBitmap(bitmap,90)
            ExifInterface.ORIENTATION_ROTATE_180-> rotateBitmap(bitmap,180)
            ExifInterface.ORIENTATION_ROTATE_270-> rotateBitmap(bitmap,270)
            else -> bitmap
        }
    }

    private fun rotateBitmap(bitmap: Bitmap, degree: Int) : Bitmap {
        val matrix = Matrix()
        matrix.postRotate(degree.toFloat())
        val rotatedBitmap = Bitmap.createBitmap(bitmap,0,0,
            bitmap.width,bitmap.height,matrix,true)
        bitmap.recycle() //将不需要的对象回收
        return rotatedBitmap
    }
    @SuppressLint("SuspiciousIndentation")
    fun showtext (string: String) {

        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            //用delicate,efficient,idle,impact,provoke，组成一个句子
            //她打扮的太漂亮了，引起了我的注意，翻译成英文，包含单词provoke
            val result = SimpleChatApi().getResponseSync("将${voiceText}翻译成英文").toString()
            //使用正则表达式，提取英文部分和中文部分
            var englishRegex = Regex("[\\x20-\\x7E]+")
            var stre = englishRegex.findAll(result).joinToString("") {it.value}.trim()
              Log.d("Miano55","sg+$result")
                withContext(Dispatchers.Main){
                  maketextc.text = voiceText
                   maketexte.text = stre
                    c = voiceText
                    e = stre
                }
            }
        }
    //提示框
    @SuppressLint("MissingInflatedId")
    private fun showCardDialog( path :String, chinese: String, english: String) {
        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(MyApplication.context).inflate(R.layout.dialog5, null)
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
         //val path  = saveBitmapToStorage(this,bitmap).toString()
       // Log.d("Mainoo5","sdb_$path")
       // Log.d("Mainoo5","sdb_$bitmap")


         //图片保存功能时间来不及了，只完成展示功能，后面有时间解决
        dialogtext.text = chinese
        dialogenglinsh.text = english
        //用图片缓存路径，更新对应的图片
        try {
            Glide.with(MyApplication.context)
                .load(imagept)
                .placeholder(R.drawable.loadtest)
                .error(R.drawable.failload)
                .into(imageView)
            dialogtext.visibility = View.GONE
        }catch (e: Exception){
            e.printStackTrace()
        }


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
            startActivity(Intent(MyApplication.context, MainActivity::class.java))
            try {
                //存储数据
                db.execSQL("insert into lifebook (path,english,chinese) values(?,?,?)",
                    arrayOf(path,english,chinese)
                )
                Toast.makeText(MyApplication.context,"收藏成功！", Toast.LENGTH_SHORT).show()
            }catch (e:Exception){
                e.printStackTrace()
            }
        }
        // 显示 Dialog
        dialog.show()
    }
    /*
    * 将 Bitmap 保存到内部存储，并返回图片的绝对路径
    */
    fun saveBitmapToStorage(context: Context, bitmap: Bitmap): String? {
        // 获取应用私有图片目录（无需权限）
        val storageDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        // 或使用内部存储：val storageDir = context.filesDir

        // 生成唯一文件名
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = "IMG_${timeStamp}.jpg"
        val imageFile = File(storageDir, fileName)

        try {
            // 将 Bitmap 写入文件
            FileOutputStream(imageFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                fos.flush()
            }
            return imageFile.absolutePath // 返回保存的绝对路径
        } catch (e: IOException) {
            e.printStackTrace()
            return null
        }
    }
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
       voiceText = text2
        //调用deepseek翻译
        showtext(voiceText)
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