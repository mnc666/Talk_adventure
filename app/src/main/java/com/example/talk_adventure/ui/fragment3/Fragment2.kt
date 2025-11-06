package com.example.talk_adventure.ui.fragment3

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.databinding.Fragment2Binding
import com.example.talk_adventure.ui.fragment1.Cameraword

class Fragment2 : Fragment() {

    private lateinit var fragment: Fragment2Binding
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        fragment = Fragment2Binding.inflate(inflater)
            //startActivity(Intent(MyApplication.context, SummaryActivity::class.java))

        fragment.show.setOnClickListener{
            startActivity(Intent(MyApplication.context, Cameraword::class.java))
        }
        return fragment!!.root
    }
}