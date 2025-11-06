package com.example.talk_adventure.ui.fragment3

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.airbnb.lottie.LottieAnimationView
import com.bumptech.glide.Glide
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.R
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.database.network.Sign
import com.example.talk_adventure.ui.fragment1.CustomCardActivity.TaskCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.Date
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider

class MakeActivity : AppCompatActivity() {
    private companion object {
        private const val CAMERA_PERMISSION_REQUEST_CODE = 1
    }
    lateinit var image :ImageView
    lateinit var maketextc : TextView
    lateinit var maketexte : TextView
    lateinit var aimake :ImageButton
    lateinit var ok : ImageButton
    var e =""
    var c = ""
    var imagepath =""
    lateinit var bitmapimg: Bitmap
    var flag = false
    // 定义回调接口
    interface TaskCallback {
        fun onResult()
    }
    var task : TaskCallback ?=null
    //豆包文生图
    // 火山官网密钥信息, 注意sk结尾有==
    val AccessKeyID = "AKLTNWVkZjJiN2JhNzI3NGE3ZmE0NDE0ZWM3OWMxNzI3M2Y"
    val SecretAccessKey = "WmpoalpEbGxNbU01TlRVNU5EUmtOVGt4T1RVeE5HRXhOemd4TkRnM1lqSQ=="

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
    val takephoto = 1
    lateinit var imageuri : Uri
    lateinit var outputImage : File
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_make)
        image = findViewById(R.id.makeimage)
        maketextc = findViewById(R.id.maketextc)
        maketexte = findViewById(R.id.maketexte)
        aimake = findViewById(R.id.aibuild)
        ok = findViewById(R.id.ok)
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
        db = dbHepler.writableDatabase
        val data = intent.getStringExtra("life")
        if (data!=null){
          e = data.split("*")[0].toString()
          c = data.split("*").last().toString()
        }
        maketextc.text = c
       maketexte.text = e
        ok.setOnClickListener {
            showCardDialog(imagepath,c,e)
        }

        aimake.setOnClickListener {
            //网络加载
            showDialog()
           showimage()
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
            mainJson.put("prompt", "$e")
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
                imagepath = url
                //切换主线程更新ui
                runOnUiThread {
                    Glide.with(this@MakeActivity)
                        .load(url)
                        .placeholder(R.drawable.loadtest)//加载过程中的图片
                        .error(R.drawable.failload)//加载失败的图片
                        .into(image)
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
    private fun showCardDialog(imagpath : String, chinese: String, english: String) {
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
            startActivity(Intent(this, MainActivity::class.java))
            //存储数据
            db.execSQL("insert into explorebook (path,english,chinese) values(?,?,?)",
                arrayOf(imagpath,english,chinese)
            )
            Toast.makeText(this,"收藏成功！", Toast.LENGTH_SHORT).show()
        }
        // 显示 Dialog
        dialog.show()
    }
}