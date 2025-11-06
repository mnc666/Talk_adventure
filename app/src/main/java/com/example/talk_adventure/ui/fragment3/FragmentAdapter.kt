package com.example.talk_adventure.ui.fragment3

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.example.talk_adventure.MainActivity


class FragmentAdapter(
    fragmentActivity: MainActivity,
    val fragmentList: List<Fragment>
) : FragmentStateAdapter(fragmentActivity) {

    override fun getItemCount()=fragmentList.size

    override fun createFragment(position: Int): Fragment {
        var l = fragmentList.get(position)
        return l
    }
}
