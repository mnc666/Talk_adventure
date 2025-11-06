package com.example.talk_adventure.tool

import android.app.Service
import android.content.Intent
import android.media.MediaPlayer
import android.os.IBinder
import android.util.Log
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R

class PlayerService : Service() {
    private var mediaPlayer: MediaPlayer?= null


    override fun onCreate() {
        super.onCreate()
        //创建并准备MediaPlayer
        mediaPlayer = MediaPlayer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        //获取要播放的音频资源活URL
        val audioUrl = intent?.getIntExtra("audio_path", R.raw.egge)
        Log.d("Main3","快速播放")
        if (audioUrl !=null){
            mediaPlayer = MediaPlayer.create(MyApplication.context,audioUrl) //设置音频路径
            //播放音频
            mediaPlayer?.start()
        }
        //如果服务被销毁，选题会自动重启服务

        return START_STICKY
    }

    override fun onBind(intent: Intent): IBinder? {
        return null //不需要绑定服务
    }

    override fun onDestroy() {
        super.onDestroy()
        //释放资源
        mediaPlayer?.apply {
            stop()
            release()
        }
    }
}