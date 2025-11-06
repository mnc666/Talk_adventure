package com.example.talk_adventure.ui.fragment2

import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.DropBoxManager
import android.util.Log
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.viewmodel.WordsModel
import okhttp3.OkHttpClient
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException


class CustomActivity : AppCompatActivity() {
    lateinit var returnm : ImageButton
    lateinit var customword :TextView
    lateinit var know :TextView
    lateinit var no_know :TextView
    lateinit var wordyb :TextView
    lateinit var customvc : ImageButton
    var path = ""
    lateinit var dbHepler : WordDatabaseHelper
     lateinit var db : SQLiteDatabase
    var worldsqlite = ""
    // 获取 Application 级的 ViewModel
    lateinit var wordsModel: WordsModel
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
    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        //牛津3000数据库
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
         db = dbHepler.writableDatabase
        setContentView(R.layout.activity_custom)
        returnm = findViewById(R.id.returnmain)
        customword = findViewById(R.id.customworld)
        know = findViewById(R.id.know)
        no_know = findViewById(R.id.no_know)
        wordyb = findViewById(R.id.worldyb)
        customvc = findViewById(R.id.customvc)
        returnm.setOnClickListener{
            startActivity(Intent(this,MainActivity::class.java))
        }
        know.setOnClickListener{
            startActivity(Intent(this,Custom1Activity::class.java).putExtra("flag","true.$worldsqlite"))
        }
        no_know.setOnClickListener{
            startActivity(Intent(this,Custom1Activity::class.java).putExtra("flag","false.$worldsqlite"))
        }
        customvc.setOnClickListener{
             playAudio(path)
        }
        wordsModel = (application as MyApplication).wordsModel
            //利用文件储存，只执行一次
            val setting1 = getSharedPreferences("name1", 0)
            val firstStart1: Boolean = setting1.getBoolean("fristStart1", true)
            if (firstStart1) {
                //第一个单词
                worldsqlite = "girl"
                customword.text = worldsqlite
                fetchWordData(worldsqlite)
                val editor: SharedPreferences.Editor = setting1.edit()
                editor.putBoolean("fristStart1", false)
                editor.commit()
                //存储第一个单词
                // db.execSQL("insert  into  schedule (name) values(?)", arrayOf("outer"))
            } else {
                //数据检测，自动更换下一个单词
                wordsModel.data.observe(this) { data ->
                    show(data.trim())
                    if (data.trim() != "gameover") {
                        db.execSQL("insert  into  schedule (name) values(?)", arrayOf("$data"))
                    }
                }
            }

    }
    @SuppressLint("Range", "SuspiciousIndentation")
    fun show(str:String) {
        var word = ""
        if (str=="gameover"){
            //判断清空了后台，从数据库掉保存进度
            //moveTolast移动到最后一条记录
          var cursor =   db.rawQuery("select name from schedule",null)
            if (cursor!=null&&cursor.moveToLast()){
                var lastname = cursor.getString(cursor.getColumnIndex("name"))
                word =lastname
                cursor.close()
            }
        }else{
            word = str
        }
        var id = 0
        val cursor = db.rawQuery("SELECT id FROM wordBook WHERE word = ?", arrayOf("$word"))
        cursor.use {
            if (it.moveToFirst()) {
                id = it.getInt(it.getColumnIndexOrThrow("id"))
            } else {
                Log.d("DBQuery", "No entry found for 'outer'")
            }
        }
        var cursor1 = db.rawQuery("select word from wordBook where id = ? ", arrayOf("${id+1}"))
        if (cursor1.moveToFirst()) {
            val world = cursor1.getString(0)  // 获取第一列的数据
            worldsqlite = world
        }
        customword.text = worldsqlite
        fetchWordData(worldsqlite)
        Log.d("DBQuery", "The id corresponding to 'outer' is: $id")
    }
    @SuppressLint("Range", "SuspiciousIndentation")
    fun show2(str:String) {
        var word = ""
        if (str=="gameover"){
            //判断清空了后台，从数据库掉保存进度
            //moveTolast移动到最后一条记录
            var cursor =   db.rawQuery("select name from schedule",null)
            if (cursor!=null&&cursor.moveToLast()){
                var lastname = cursor.getString(cursor.getColumnIndex("name"))
                word =lastname
                cursor.close()
            }
        }else{
            word = str
        }
        var id = 0
        val cursor = db.rawQuery("SELECT id FROM wordBook WHERE word = ?", arrayOf("$word"))
        cursor.use {
            if (it.moveToFirst()) {
                id = it.getInt(it.getColumnIndexOrThrow("id"))
            } else {
                Log.d("DBQuery", "No entry found for 'outer'")
            }
        }
        var cursor1 = db.rawQuery("select word from wordBook where id = ? ", arrayOf("${id+1}"))
        if (cursor1.moveToFirst()) {
            val world = cursor1.getString(0)  // 获取第一列的数据
            worldsqlite = world
        }
        customword.text = worldsqlite
        fetchWordData(worldsqlite)
       // Log.d("DBQuery", "The id corresponding to 'outer' is: $id")
    }

    //免费的查询单词api,查询音标有点问题，有时间再修改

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
                    //runOnUiThread {
                       // Toast.makeText(this@CustomActivity, "请求不成功", Toast.LENGTH_SHORT).show()
                   // }
                }
            }
        })
    }
    fun extractPhoneticAndAudio(jsonData: String): List<Pair<String, String>> {
        val gson = Gson()
        val wordEntries: List<WordEntry> = gson.fromJson(jsonData, Array<WordEntry>::class.java).toList()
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
}