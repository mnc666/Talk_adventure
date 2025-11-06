package com.example.talk_adventure.ui.fragment3

import android.annotation.SuppressLint
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.adapter.Cards
import com.example.talk_adventure.adapter.LifeAdapter
import com.example.talk_adventure.adapter.SummaryAdapter
import com.example.talk_adventure.database.local.WordDatabaseHelper
import com.example.talk_adventure.databinding.FragmentLifeBinding
import com.example.talk_adventure.databinding.FragmentSearchBinding


class LifeFragment : Fragment() {
    lateinit var dbHepler : WordDatabaseHelper
    lateinit var db : SQLiteDatabase
    lateinit var recyclerView: RecyclerView
    var cardslist  =  ArrayList<Cards>()
    var flag = false
    var wordnames =""
    var imagpath =""
    var textc = ""
    var texte = ""
    private lateinit var fragment: FragmentLifeBinding
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        fragment = FragmentLifeBinding.inflate(inflater)
        dbHepler = WordDatabaseHelper(MyApplication.context, "WordBook.db", 1)
        db = dbHepler.writableDatabase
        recyclerView = fragment.recyclerlife
        //初始化
        init()
        val layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
        recyclerView.layoutManager = layoutManager
        val adapter = LifeAdapter(MyApplication.context,cardslist)
        recyclerView.adapter = adapter
        return fragment!!.root
    }
    @SuppressLint("Range")
    fun init() {
        try {
            var cursor = db.rawQuery("select * from lifebook", null)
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
            Toast.makeText(MyApplication.context,"没有保存数据", Toast.LENGTH_SHORT).show()
        }
    }

}