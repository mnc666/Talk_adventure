package com.example.talk_adventure.ui.fragment1

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Log
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.example.talk_adventure.R
import io.github.sceneview.sample.setFullScreen

class CameraRgActivity : AppCompatActivity(R.layout.activity_camera_rg) {
    lateinit var index: String
    var meaning = "models/apple.glb"
    @SuppressLint("SuspiciousIndentation")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        index = intent.getStringExtra("index").toString()

        //判断加载什么模型
        Log.d("Main2activity", "have $index")
        select(index)

        //加载模型
        setFullScreen(
            findViewById(R.id.rootView),
            fullScreen = true,
            hideSystemBars = false,
            fitsSystemWindows = false
        )
        val fragment = CamerRgFragment()
        val bundle = Bundle()
        //传值
        bundle.putString("key1", meaning)
        fragment.arguments = bundle
        val transaction = supportFragmentManager.beginTransaction()
        transaction.add(R.id.containerFragment, fragment)
        transaction.commit()
    }

    fun select(index: String) {
        when (index) {
            "1" -> meaning = "models/dog.glb"
            "2" -> meaning = "models/chick.glb"
            "3" -> meaning = "models/bird.glb"
            "4" -> meaning = "models/candy.glb"
            "5" -> meaning = "models/bee.glb"
            "6" -> meaning = "models/milk.glb"
            "7" -> meaning = "models/bread.glb"
            "8" -> meaning = "models/noodle.glb"
            "9" -> meaning = "models/fish.glb"
            "10" -> meaning = "models/cake.glb"
        }
    }
}