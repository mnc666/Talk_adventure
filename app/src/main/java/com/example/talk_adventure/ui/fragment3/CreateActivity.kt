package com.example.talk_adventure.ui.fragment3

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.airbnb.lottie.LottieAnimationView
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.R
import com.example.talk_adventure.adapter.ShowAdapter
import com.example.talk_adventure.adapter.Word
import com.example.talk_adventure.adapter.WordsAdapter
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.database.network.SimpleChatApi
import com.hitomi.cmlibrary.CircleMenu
import com.hitomi.cmlibrary.OnMenuSelectedListener
import com.hitomi.cmlibrary.OnMenuStatusChangeListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CreateActivity : AppCompatActivity() {
    lateinit var circleMenu: CircleMenu
    lateinit var return2 : ImageButton
    lateinit var textn: EditText
    lateinit var textv: EditText
    lateinit var textadj: EditText
    lateinit var textadv: EditText
    lateinit var textprep: EditText
    lateinit var compelte : ImageButton
    lateinit var aizj :ImageButton
    lateinit var aizd :ImageButton
    lateinit var znfy :ImageButton
    lateinit var textee : EditText
    lateinit var textcc : TextView
    lateinit var worde : TextView
    lateinit var wordc : TextView
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase
    // 定义一个动态数组 MutableList,记录索引
    val names = mutableListOf<Word>()
    var n = ""
    var adv = ""
    var adj = ""
    var prep =""
    var v = ""
    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_create)
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
        db = dbHepler.writableDatabase
       circleMenu = findViewById<CircleMenu>(R.id.circleMenu)
        return2 = findViewById(R.id.retrun2)
        textn = findViewById(R.id.textn)
        textv = findViewById(R.id.textv)
        textadj = findViewById(R.id.textadj)
        textadv = findViewById(R.id.textadv)
        textprep = findViewById(R.id.textprep)
        compelte = findViewById(R.id.complete)
         aizj = findViewById(R.id.aikx)
         aizd = findViewById(R.id.aizd)
       znfy = findViewById(R.id.znfy)
        textee = findViewById(R.id.textee)
        textcc = findViewById(R.id.textcc)
        return2.setOnClickListener {
            startActivity(Intent(this,MainActivity::class.java))
        }
        aizj.setOnClickListener {
            var str = textn.text.toString() + textv.text.toString() +textadj.text.toString()+textadv.text.toString() +textprep.text.toString()
             showtext1(str)
        }
        aizd.setOnClickListener {
            var str = textee.text.toString()
            showtext2(str)
        }
        znfy.setOnClickListener {
            var str = textee.text.toString()
            showtext3(str)
        }
        compelte.setOnClickListener {
            var str1 = textee.text.toString()
            var str2 = textcc.text.toString()
            startActivity(Intent(this,MakeActivity::class.java).putExtra("life","${str1}*${str2}"))
        }
        showCustomDialog1("已经自动将用户记忆好的单词，根据词性存入对应的词性库，点击查询按钮，可以查看！")
        circleMenu.setMainMenu(Color.parseColor("#FFFFFF"), R.drawable.wordsearch, R.drawable.close)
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
                            showCustomDialog("n")
                        }

                    }

                    1 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            showCustomDialog("v")
                        }

                    }

                    2 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            showCustomDialog("adv")
                        }
                    }

                    3 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            showCustomDialog("prep")
                        }
                    }

                    4 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            showCustomDialog("adj")
                        }
                    }
                    5 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            showCustomDialog("conj")
                        }
                    }
                    6 -> {
                        lifecycleScope.launch {
                            //过渡动画
                            delay(1000)
                            showCustomDialog("pron")
                        }
                    }
                }
            })

    }
    //单词卡片
    @SuppressLint("MissingInflatedId")
    private fun showCustomDialog(str : String) {

        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog7, null)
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
        val showrecy : RecyclerView = dialogView.findViewById(R.id.showrecyview)
        val close4 : ImageButton = dialogView.findViewById(R.id.close4)
        val layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
        showrecy.layoutManager = layoutManager
        searchfor(str)
        //  val data = listOf("Item 1", "Item 2", "Item 3", "Item 4", "Item 5", "Item 6","Item 1", "Item 2", "Item 3", "Item 4", "Item 5", "Item 6")
        val adapter = ShowAdapter(this,names)
        showrecy.adapter = adapter
        close4.setOnClickListener{
            dialog.dismiss()
        }
        adapter.onCheckPassListener = object : ShowAdapter.OnCheckPassListener{
            override fun onCheckPassed(string: String) {
                add(str,string)
            }
        }
        // 显示 Dialog
        dialog.show()
    }
    @SuppressLint("Range")
    fun searchfor (str: String){
        //每次清空数据，避免累加
        if (names.isNotEmpty()){
            names.clear()
        }
      //  var a = ""
        try {
            var cursor = db.query("characteristicpart", null,null,null,null,null,null)
            if (cursor.moveToFirst()) {
                do {
                    val word = cursor.getString(cursor.getColumnIndex("$str"))
                   // a+=word
                    if (word!=null){
                        names.add(Word(word))
                    }
                   // Log.d("Miano5","zdfvd $word")
                } while (cursor.moveToNext())
            }

            cursor.close()
        }catch (e:Exception){
            e.printStackTrace()
        }
       // Log.d("Miano5","zdfvd$a")
    }
    @SuppressLint("SuspiciousIndentation")
    fun showtext (str: String, string: String) {
        var textquest = ""
        when(str){
           "n"->{
             textquest = "对${string} 进行翻译,返回格式 英文*n.中文，如果${string} 不是名词，返回格式为 ${string}是？词。-.中文"
           }
            "v"->{
                textquest = "对${string} 进行翻译,返回格式 英文*v.中文，如果${string} 不是动词，返回格式为 ${string}是？词。-.中文"
            }
            "adj"->{
                textquest = "对${string} 进行翻译,返回格式 英文*adj.中文，如果${string} 不是形容词，返回格式为 ${string}是？词。-.中文"
            }
            "adv"->{
                textquest = "对${string} 进行翻译,返回格式 英文*adv.中文，如果${string} 不是副词，返回格式为 ${string}是？词。-.中文"
            }
            "prep"->{
                textquest = "对${string} 进行翻译,返回格式 所有对应的英文介词词汇，如果${string} 不是介词，返回格式为 ${string}是？词和?词。-.中文"
            }
        }
        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            //用delicate,efficient,idle,impact,provoke，组成一个句子
            //她打扮的太漂亮了，引起了我的注意，翻译成英文，包含单词provoke
            val result = SimpleChatApi().getResponseSync("$textquest").toString()
              if (result.contains("-")){
                  withContext(Dispatchers.Main) {
                          worde.text = "NO"
                      wordc.text  = result.split("-")[0]
                  }
              }else{
                  withContext(Dispatchers.Main) {
                      worde.text = result.split("*") [0]
                      wordc.text = result.split("*").last()
                      add(str,result.split("*")[0])
                  }
              }
            if(str == "prep") {
                withContext(Dispatchers.Main){
                    worde.text = "介词如下"
                }
            }
                //文生图
             //   showimage()
        }
    }
    fun showtext1 (str: String) {

        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            //用delicate,efficient,idle,impact,provoke，组成一个句子
            //她打扮的太漂亮了，引起了我的注意，翻译成英文，包含单词provoke
            val result1 = SimpleChatApi().getResponseSync("用${str}造一个句子，返回格式为 英文.*中文。").toString()
            Log.d("Maino55","哦啦啦_$result1")
            withContext(Dispatchers.Main){
                      if (result1 !="null"){
                          textee.setText(result1.split("*")[0])
                          textcc.text = result1.split("*").last()
                      }
                  }
            //文生图
            //   showimage()
        }
    }
    fun showtext2 (str: String) {
        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            val result2 = SimpleChatApi().getResponseSync("判断 $str 是否正确，以文本形式返回").toString()
            Log.d("Maino55","哦啦啦_$result2")
            withContext(Dispatchers.Main){
                if (result2 !="null"){
                   showDialog(result2)
                }
            }
            //文生图
            //   showimage()
        }
    }
    fun showtext3 (str: String) {
        // 使用示例（同步在协程中调用）：豆包chat
        lifecycleScope.launch(Dispatchers.IO) {
            //用delicate,efficient,idle,impact,provoke，组成一个句子
            //她打扮的太漂亮了，引起了我的注意，翻译成英文，包含单词provoke
            val result3 = SimpleChatApi().getResponseSync("翻译${str} ，返回格式：一句中文翻译").toString()
            Log.d("Maino55","哦啦啦_$result3")
            withContext(Dispatchers.Main){
                if (result3 !="null"){
                    textcc.text = result3
                }
            }
            //文生图
            //   showimage()
        }
    }
    fun add(str:String,string: String){
        when(str){
            "n"->{
                //获取最新的文本
                n = textn.text.toString()
                n= n+string+","
                textn.setText(n)
            }
            "v"->{
                //获取最新的文本
                v = textv.text.toString()
                v = v+string+","
                textv.setText(v)
                    }
            "adj"->{
                //获取最新的文本
                adj = textadj.text.toString()
                adj = adj + string+","
                textadj.setText(adj)
            }
            "adv"->{
                //获取最新的文本
                adv = textadv.text.toString()
                adv = adv + string+","
                textadv.setText(adv)
            }
            "prep"->{
                //获取最新的文本
                prep = textprep.text.toString()
                prep = prep + string+","
                textprep.setText(prep)
            }
            "conj"->{
                //获取最新的文本
                prep = textprep.text.toString()
                prep = prep + string+","
                textprep.setText(prep)
            }
            "pron"->{
                //获取最新的文本
                prep = textprep.text.toString()
                prep = prep + string+","
                textprep.setText(prep)
            }
        }
    }
    //诊断卡片
    @SuppressLint("MissingInflatedId")
    private fun showDialog(str : String) {

        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog6, null)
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
        val textc: TextView= dialogView.findViewById(R.id.diagnose)
        val close2 : ImageButton = dialogView.findViewById(R.id.close2)
        textc.text = str
        close2.setOnClickListener{
            dialog.dismiss()
        }
        // 显示 Dialog
        dialog.show()
    }
    //提示框
    @SuppressLint("MissingInflatedId")
    private fun showCustomDialog1(content : String  ) {
        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog8, null)
        dialog.setContentView(dialogView)

        // 设置弹窗属性
        dialog.setCancelable(false) // 点击外部是否关闭
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        // 获取视图中的控件并设置功能
        val dialogMessage: TextView = dialogView.findViewById(R.id.dialog_content11)
        val dialogButton: LottieAnimationView = dialogView.findViewById(R.id.dialog_button11)

        dialogMessage.text = content
        dialogButton.setAnimation(R.raw.balloon)
        dialogButton.loop(true)
        dialogButton.playAnimation()
        dialogButton.setOnClickListener {
            dialog.dismiss() // 关闭弹窗
        }
        // 显示 Dialog

        dialog.show()
    }
}