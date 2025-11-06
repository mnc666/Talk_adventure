package com.example.talk_adventure.ui.fragment3

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.database.network.SimpleChatApi
import com.example.talk_adventure.databinding.Fragment1Binding
import com.example.talk_adventure.databinding.Fragment2Binding
import com.example.talk_adventure.ui.fragment2.CustomActivity
import com.hitomi.cmlibrary.CircleMenu
import com.hitomi.cmlibrary.OnMenuSelectedListener
import com.hitomi.cmlibrary.OnMenuStatusChangeListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Fragment1 : Fragment() {

    private lateinit var fragment: Fragment1Binding
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase
    lateinit var worde : TextView
    lateinit var wordc : TextView
    //记录查询的单词和存储单词
    var word = ""
    @SuppressLint("Range")
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        fragment = Fragment1Binding.inflate(inflater)
        dbHepler = WordDatabaseHelper(MyApplication.context, "WordBook.db", 1)
         db = dbHepler.writableDatabase
        var cursor =   db.rawQuery("select remember from progress",null)
        var i = 0
        if (cursor.moveToFirst()){
            do {
                val name = cursor.getString(cursor.getColumnIndex("remember"))
                i++
            }while (cursor.moveToNext())
        }
        cursor.close()
        fragment.number.text =i.toString()
        fragment.number1.text=i.toString()
        fragment.number2.text=i.toString()
        fragment.study.setOnClickListener{
            startActivity(Intent(MyApplication.context, CustomActivity::class.java))
        }
        fragment.lifeexplore.setOnClickListener {
            startActivity(Intent(MyApplication.context, SelectActivity::class.java))
        }
        fragment.review.setOnClickListener {
            startActivity(Intent(MyApplication.context, CreateActivity::class.java))
        }
        fragment.searchc.setOnClickListener {
            showCustomDialog()
        }
        fragment.searchword.setOnClickListener {
            showCustomDialog()
        }

        return fragment!!.root
    }
    //单词卡片
    @SuppressLint("MissingInflatedId")
    private fun showCustomDialog() {

        // 创建 Dialog
        val dialog = Dialog(activity as MainActivity)
        val dialogView = LayoutInflater.from(activity as MainActivity).inflate(R.layout.dialog3, null)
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
                                Toast.makeText(activity as MainActivity,"已经存入名词词库", Toast.LENGTH_SHORT).show()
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
                                Toast.makeText(activity as MainActivity,"已经存入动词词库", Toast.LENGTH_SHORT).show()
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
                                Toast.makeText(activity as MainActivity,"已经存入副词词库", Toast.LENGTH_SHORT).show()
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
                                Toast.makeText(activity as MainActivity,"已经存入介词词库", Toast.LENGTH_SHORT).show()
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
                                Toast.makeText(activity as MainActivity,"已经存入形容词词库", Toast.LENGTH_SHORT).show()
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
                                Toast.makeText(activity as MainActivity,"已经存入连词词库", Toast.LENGTH_SHORT).show()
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
                                Toast.makeText(activity as MainActivity,"已经存入代词词库", Toast.LENGTH_SHORT).show()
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
}