package com.example.talk_adventure.database.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import android.widget.Toast

class WordDatabaseHelper(val context: Context,name: String,version: Int)
    : SQLiteOpenHelper(context,name,null,version) {
        //词汇表
        private val wordBook = "create table wordBook (" +
                " id integer primary key autoincrement," +
                "word text)"
    //记录用户当前背到那个单词了
        private val schedule = "create table schedule (" +
            " id integer primary key autoincrement," +
            "name text)"
    //用户学习进度表
    private val progress = "create table progress (" +
            " id integer primary key autoincrement," +
            "forget string,"+
            "remember string)"
    //词性表
    private val characteristicpart = "create table characteristicpart (" +
            " id integer primary key autoincrement," +
            "n string,"+
            "v string,"+
            "adv string,"+
            "adj string,"+
            "prep string,"+
            "conj string,"+
            "pron string)"
    //记录场景卡片数据
    private val card = "create table card (" +
            " id integer primary key autoincrement," +
            "path string," +
            "english string," +
            "chinese string," +
            "name text)"
    //记录场景卡片数据
    private val explorebook = "create table explorebook (" +
            " id integer primary key autoincrement," +
            "path string," +
            "english string," +
            "chinese string," +
            "names text)"
    //记录场景卡片数据
    private val lifebook = "create table lifebook (" +
            " id integer primary key autoincrement," +
            "path string," +
            "english string," +
            "chinese string)"

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(wordBook)
        db.execSQL(card)
        db.execSQL(schedule)
        db.execSQL(progress)
        db.execSQL(explorebook)
        db.execSQL(lifebook)
        db.execSQL(characteristicpart)
        Toast.makeText(context,"建表成功",Toast.LENGTH_SHORT).show()
        Log.d("Maino4","dxdx建表成功")
    }

    override fun onUpgrade(db: SQLiteDatabase?, oldVersion: Int, newVersion: Int) {
        TODO("Not yet implemented")
    }

}