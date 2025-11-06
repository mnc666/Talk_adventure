package com.example.talk_adventure

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import com.example.talk_adventure.viewmodel.WordsModel
import com.iflytek.cloud.SpeechConstant
import com.iflytek.cloud.SpeechUtility

class MyApplication  : Application() {
    // 创建全局的 ViewModelStore
    val wordsModel: WordsModel by lazy {
        ViewModelProvider.AndroidViewModelFactory.getInstance(this).create(WordsModel::class.java)
    }
    companion object{
        lateinit var context: Context
    }
    override fun onCreate(){
        super.onCreate()
        context = applicationContext
        SpeechUtility.createUtility(this, SpeechConstant.APPID + "=27c6d600");
    }
}