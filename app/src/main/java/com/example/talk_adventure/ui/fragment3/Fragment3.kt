package com.example.talk_adventure.ui.fragment3

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.bumptech.glide.Glide
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.databinding.Fragment3Binding
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator

class Fragment3 : Fragment() {
    private lateinit var fragment: Fragment3Binding
    private lateinit var fragmentlist: List<Fragment>
    private lateinit var tabNameList: List<String>
    private lateinit var fragmentAdapter: FragmentAdapter
    var textu = ""
    var textm = ""
    var imagepath = ""
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        fragment = Fragment3Binding.inflate(inflater)
        //初始化
        initdata()
        //将viewpager2与tablayout关联起来
        fragmentAdapter = FragmentAdapter(activity as MainActivity, fragmentlist)
          fragment.viewPager.adapter = fragmentAdapter
        //通过mediator 将TabLayout和viewpager2 关联起来 ，将自动跟剧position下标将对应的标签进行修改
        var mediator =
            TabLayoutMediator(fragment.tabLayout, fragment.viewPager,
                object : TabLayoutMediator.TabConfigurationStrategy {
                    @Override
                    override fun onConfigureTab(tab: TabLayout.Tab, position: Int) {
                        tab.text = tabNameList.get(position)
                    }
                })
        mediator.attach()
        //更改指示器颜色
        fragment.tabLayout.setSelectedTabIndicatorColor(Color.parseColor("#FFE0B2"))
       //点击字体颜色

        fragment.setting.setOnClickListener {
            startActivity(Intent(MyApplication.context,FixActivity::class.java))
        }




        return fragment!!.root
    }
    protected fun initdata() {
        fragmentlist = ArrayList<Fragment>()
        (fragmentlist as ArrayList<Fragment>).add(SearchFragment())
        (fragmentlist as ArrayList<Fragment>).add(LifeFragment())
        tabNameList = ArrayList<String>()
        (tabNameList as ArrayList<String>).add("词汇卡片")
        (tabNameList as ArrayList<String>).add("生活卡片")
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        var text = arguments?.getString("data_key").toString()
        var uri = arguments?.getParcelable<Uri>("data_image")
        if (text!="null"){
            Log.d("Main55","$text")
            textu = text.split("*")[0]
            textm = text.split("*").last()
            fragment.text1.text = textu
            fragment.text2.text = textm
        }
        if (uri!=null){
            Glide.with(this).load(uri).into(fragment.image1)
        }
      //  Log.d("Main55","ni好")
      //  Log.d("Main55","$uri")
    }
}