package com.example.talk_adventure.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.database.local.WordDatabaseHelper

class WordsModel : ViewModel() {
    private val _data = MutableLiveData<String>("gameover")
    val data: LiveData<String> get() = _data
    var num = 0
    fun updateData(newData: String) {
        _data.value =newData
    }
    fun updatanum(){
      num++
    }
}