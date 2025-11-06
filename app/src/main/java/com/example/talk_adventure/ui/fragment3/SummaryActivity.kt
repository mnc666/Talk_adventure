package com.example.talk_adventure.ui.fragment3

import android.annotation.SuppressLint
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.R
import com.example.talk_adventure.adapter.Cards
import com.example.talk_adventure.adapter.SummaryAdapter
import com.example.talk_adventure.database.local.WordDatabaseHelper


class SummaryActivity : AppCompatActivity() {
    lateinit var toMain : ImageButton
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase
    lateinit var recyclerView: RecyclerView
    var cardslist  =  ArrayList<Cards>()
    var flag = false
    var wordnames =""
    var imagpath =""
    var textc = ""
    var texte = ""
    var flagdata = ""
   lateinit var cursor :Cursor

    @SuppressLint("SuspiciousIndentation", "MissingInflatedId", "Range")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_summary)
        enableEdgeToEdge()

         toMain = findViewById(R.id.tomain)
        dbHepler = WordDatabaseHelper(this, "WordBook.db", 1)
        db = dbHepler.writableDatabase
        recyclerView = findViewById(R.id.recyviewsum)
        var database = intent.getStringExtra("database")
        if (database == "life"){
            flagdata = "no"
        }else{
            flagdata = "ok"
        }
        //初始化
        init()
        val layoutManager = LinearLayoutManager(this)
        layoutManager.orientation = LinearLayoutManager.HORIZONTAL
        recyclerView.layoutManager = layoutManager
        // 设置分页对齐（关键）
        val snapHelper = PagerSnapHelper()
        snapHelper.attachToRecyclerView(recyclerView)
        val adapter = SummaryAdapter(this,cardslist,flagdata)

        recyclerView.adapter = adapter
       // 初始化位置到中间
        val middle = Int.MAX_VALUE / 2
        recyclerView.scrollToPosition(middle)
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    val layoutManager = recyclerView.layoutManager as LinearLayoutManager
                    val firstVisible = layoutManager.findFirstVisibleItemPosition()
                    updateDots(firstVisible)
                }
            }
        })
        toMain.setOnClickListener {
            startActivity(Intent(this,MainActivity::class.java))
        }

    }
    @SuppressLint("Range")
    fun init() {
        try {
            if (flagdata =="ok"){
                 cursor = db.rawQuery("select * from explorebook", null)
            }else{
                 cursor = db.rawQuery("select * from lifebook", null)
            }
            if (cursor.moveToFirst()) {
                do {
                    imagpath = cursor.getString(cursor.getColumnIndex("path"))
                    textc = cursor.getString(cursor.getColumnIndex("chinese"))
                    texte = cursor.getString(cursor.getColumnIndex("english"))
                    cardslist.add(Cards(texte, textc, imagpath))
                } while (cursor.moveToNext())
            }
            cursor.close()
        } catch (e: Exception) {
           Toast.makeText(this,"没有保存数据",Toast.LENGTH_SHORT).show()
        }
    }
    fun updateDots(position: Int) {
        val realPos = position % cardslist.size
        val dotsLayout = findViewById<LinearLayout>(R.id.dotsLayout)

        dotsLayout.removeAllViews()
        cardslist.indices.forEach { index ->
            val dot = ImageView(this).apply {
                setImageResource(
                    if (index == realPos) R.drawable.circle1
                    else R.drawable.circle2
                )
            }
            // 创建布局参数并设置 margin（单位是像素）
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(8, 8, 8, 8) // 分别为左、上、右、下的 margin

            // 设置到 ImageView 上
            dot.layoutParams = params
            dotsLayout.addView(dot)
        }
    }

}