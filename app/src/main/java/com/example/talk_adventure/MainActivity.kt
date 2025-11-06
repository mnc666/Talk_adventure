package com.example.talk_adventure

import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.graphics.Color.*
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils.replace
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.Glide
import com.example.talk_adventure.adapter.WordsAdapter
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.databinding.ActivityMainBinding
import com.example.talk_adventure.ui.fragment1.Cameraword
import com.example.talk_adventure.ui.fragment2.CustomActivity
import com.example.talk_adventure.ui.fragment3.Fragment1
import com.example.talk_adventure.ui.fragment3.Fragment2
import com.example.talk_adventure.ui.fragment3.Fragment3
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.sothree.slidinguppanel.SlidingUpPanelLayout
class MainActivity : AppCompatActivity() {

    private lateinit var slidingLayout: SlidingUpPanelLayout
    lateinit var frame : FrameLayout
    lateinit var btnation : BottomNavigationView
    lateinit var imageview: ImageView
    lateinit var down: ImageButton
    lateinit var custom: LinearLayout
    lateinit var associate: LinearLayout
    lateinit var wordname : TextView
    // 定义一个动态数组 wordList,记录单词库
    val wordlist = mutableListOf<String>()
    lateinit var option1 : TextView
    lateinit var option2 : TextView
    lateinit var option3 : TextView
    //pop下拉框
    // 获取显示下拉框的锚点视图
    lateinit var anchorView1 :TextView
    lateinit var change: ImageButton
    lateinit var  popupWindow : PopupWindow
    var flag = false
    var flag1 = false
    // 定义一个动态数组 MutableList,记录索引
    val names = mutableListOf<String>()
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase
    var path =""
    var english=""
    var chinese =""
    private lateinit var activityViewBindings: ActivityMainBinding

    @SuppressLint("SuspiciousIndentation", "MissingInflatedId", "ResourceAsColor")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activityViewBindings = ActivityMainBinding.inflate(layoutInflater)
        setContentView(activityViewBindings?.root)

        enableEdgeToEdge()
        //牛津3000数据库
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
        //db = dbHepler.writableDatabase
        init()
        //pop下拉框
        // 获取显示下拉框的锚点视图
        anchorView1 = findViewById(R.id.spinner1)
        change = findViewById(R.id.change)
        // 假设有一个占位视图作为触发下拉框的地方
// 创建一个 PopupWindow

        // 加载自定义的下拉菜单布局
        val popupView: View = LayoutInflater.from(this).inflate(R.layout.popup1, null)
        // 创建 PopupWindow 时设置背景（关键！）
        popupWindow = PopupWindow(popupView, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ColorDrawable(TRANSPARENT)) // 必须设置背景
            isOutsideTouchable = false
            isFocusable = true
        }



        // 设置每个文本项的点击事件
         option1 = popupView.findViewById(R.id.item1)
         option2 = popupView.findViewById(R.id.imageitem)
        option3 = popupView.findViewById(R.id.item2)

        // 获取 SlidingUpPanelLayout
        slidingLayout = findViewById(R.id.sliding_layout)
       // imageview = findViewById(R.id.image)
        down = findViewById(R.id.down)
        frame = findViewById(R.id.frame1)
        btnation = findViewById(R.id.btnationn)
        associate = findViewById(R.id.assoicate)
        custom = findViewById(R.id.custom)
        wordname = findViewById(R.id.wordname)
        imageview = findViewById(R.id.imagem)
        val a = intent.getIntExtra("flag",0)
        val b = intent.getStringExtra("data")
        var c = intent.getParcelableExtra<Uri>("image")
        if (a==1){
           // Log.d("Main55","ni好")
            //Log.d("Main55","$c")
            val fragment3 = Fragment3().apply {
                arguments = Bundle().apply {
                    putString("data_key",b)
                    putParcelable("data_image",c)
                }
            }
            //更改背景颜色
            imageview.setBackgroundColor(Color.parseColor("#BBDEFB"))
            //指示器选中
            btnation.selectedItemId = R.id.shaft
            //切换碎片
            replaceFragment(fragment3)
        }else{
            //进入加载首页
            replaceFragment(Fragment1())
        }

        // 假设 bottomNavigationView 为 BottomNavigationView 的实例
    btnation.itemActiveIndicatorColor = ColorStateList.valueOf(Color.parseColor("#FFE0B2"))
        activityViewBindings.btnationn.setOnNavigationItemSelectedListener {
            when (it.itemId) {
                R.id.home1 -> {
                    imageview.setBackgroundColor(Color.parseColor("#96FFF9C4"))
                    replaceFragment(Fragment1())
                }
                R.id.prefix -> {
                    imageview.setBackgroundColor(Color.parseColor("#FFFFFF"))
                    replaceFragment(Fragment2())
                }
                R.id.shaft -> {
                    imageview.setBackgroundColor(Color.parseColor("#BBDEFB"))
                    replaceFragment(Fragment3())
                }
                else -> {
                    imageview.setBackgroundColor(Color.parseColor("#96FFF9C4"))
                    replaceFragment(Fragment1())
                }
            }
        }
       btnation.itemIconTintList = null
        //先隐藏option3
        option3.visibility = View.GONE
        option1.setOnClickListener {
            popupWindow.dismiss();
        }
        option2.setOnClickListener {
            flag1 =!flag1
            if (flag1){
                option3.visibility = View.VISIBLE
            }else{
                option3.visibility = View.GONE
            }
        }
        option3.setOnClickListener{
            popupWindow.dismiss();
        }

        // 点击锚点视图弹出 PopupWindow
        anchorView1.setOnClickListener {
            option1.text = english
            option3.text = chinese
            popupWindow.showAsDropDown(anchorView1)
        };
        change.setOnClickListener {
            showRecyclerPopup(change)
            //imageview.setImageResource(R.drawable.test)
        }

        // 展开按钮点击事件：设置面板状态为展开
        /*
        test1.setOnClickListener {
            slidingLayout.panelState = SlidingUpPanelLayout.PanelState.EXPANDED
            replaceFragment(Fragment1())
        }
 */
        // 收回按钮点击事件：设置面板状态为收回
        down.setOnClickListener {
            slidingLayout.panelState = SlidingUpPanelLayout.PanelState.COLLAPSED
        }
        //取消监听
        slidingLayout.setFadeOnClickListener(null)


    }
    private fun replaceFragment(fragment: Fragment): Boolean {
        var fragmenttrasion = supportFragmentManager.beginTransaction().apply {
            replace(R.id.frame1, fragment)
            commit()
        }
        return true
    }

    @SuppressLint("Range")
    fun searchfor (){
        //每次清空数据，避免累加
        if (names.isNotEmpty()){
            names.clear()
        }
        db.rawQuery("SELECT name FROM card", null).use { cursor ->
            // 4. 改用更安全的列索引获取方式
            val nameColumnIndex = cursor.getColumnIndex("name").takeIf { it >= 0 }
                ?: return@use // 如果列不存在则提前退出

            // 5. 优化遍历逻辑
            while (cursor.moveToNext()) { // 更直观的遍历方式
                val word = cursor.getString(nameColumnIndex) // 6. 变量作用域限定在循环内
                names.add(word)
            }
        }
    }
    @SuppressLint("Range")
    fun show(str:String) {
        var word = str.trim()
        wordname.text = str.trim()
        try {
            var id = 0
            val cursor = db.rawQuery("SELECT id FROM card WHERE name = ?", arrayOf("$word"))
            cursor.use {
                if (it.moveToFirst()) {
                    id = it.getInt(it.getColumnIndexOrThrow("id"))
                } else {
                    Log.d("DBQuery", "No entry found for 'outer'")
                }
            }
            cursor.close()
            val cursor1 = db.rawQuery("SELECT path, english, chinese FROM card WHERE id = ?", arrayOf("$id"))
            if (cursor1.moveToFirst()) {
                // 根据列名获取对应列的索引，并读取数据
                path = cursor1.getString(cursor1.getColumnIndex("path"))
                english = cursor1.getString(cursor1.getColumnIndex("english"))
                chinese = cursor1.getString(cursor1.getColumnIndex("chinese"))
                // 这里可以使用获取到的变量，比如显示日志或更新界面
                Log.d("DB", "path: $path, english: $english, chinese: $chinese")
            }
// 记得关闭 Cursor 以释放资源
            cursor1.close()
            runOnUiThread {
                option1.text = english
                option3.text = chinese
            }
            //用图片缓存路径，更新对应的图片
            Glide.with(this)
                .load(path)
                .onlyRetrieveFromCache(true)
                .placeholder(R.drawable.loadtest)
                .error(R.drawable.failload)
                .into(imageview)
        }catch (e:Exception){
        }
    }

    fun showRecyclerPopup(anchorView: View) {
        val context = anchorView.context
        val popupView = LayoutInflater.from(context).inflate(R.layout.popuprecyview, null)

        // 初始化 RecyclerView
        val recyclerView = popupView.findViewById<RecyclerView>(R.id.recyclerView)
        val layoutManager = StaggeredGridLayoutManager(2,StaggeredGridLayoutManager.VERTICAL)
        recyclerView.layoutManager = layoutManager
        searchfor()
      //  val data = listOf("Item 1", "Item 2", "Item 3", "Item 4", "Item 5", "Item 6","Item 1", "Item 2", "Item 3", "Item 4", "Item 5", "Item 6")
        val adapter = WordsAdapter(names) { item ->
            show(item)
            popupWindow.dismiss() // 点击后关闭弹窗
        }
        recyclerView.adapter = adapter

        // 创建 PopupWindow
        val popupWindow = PopupWindow(
            popupView,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            // 必须设置背景，否则点击外部无法关闭
            setBackgroundDrawable(ColorDrawable(TRANSPARENT))
            isOutsideTouchable = true // 允许点击外部关闭
            elevation = 10f // 设置阴影（API 21+）
        }
        // 显示在锚点视图下方
        popupWindow.showAsDropDown(anchorView)
    }

    fun init(){
         db = dbHepler.writableDatabase
        //利用文件储存，让插入数据只执行一次
        val setting = getSharedPreferences("name", 0)
        val firstStart: Boolean = setting.getBoolean("fristStart", true)
        if (firstStart) {
            collect()
            for (i in 0..(wordlist.size-1)){
                db.execSQL("insert into wordBook (word) values(?)",arrayOf("${wordlist[i]}"))
            }
            val editor: SharedPreferences.Editor = setting.edit()
            editor.putBoolean("fristStart", false)
            editor.commit()
        }
    }
    fun collect(){
        wordlist.add("girl")
        wordlist.add("run")
        wordlist.add("little")
        wordlist.add("quickly")
        wordlist.add("toward")
        wordlist.add("boy")
        wordlist.add("seed")
        wordlist.add("confirm")
        wordlist.add("valuble")
        wordlist.add("pretty")
        wordlist.add("in")
    }
}
