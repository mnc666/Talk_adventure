package com.example.talk_adventure.adapter

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.talk_adventure.R
import de.hdodenhof.circleimageview.CircleImageView

class Word1Adapter(val context: Context, val cardList : List<Card>)
    : RecyclerView.Adapter<Word1Adapter.ViewHolder>(){
    inner class ViewHolder(view: View) :RecyclerView.ViewHolder(view){
        val cardimg : CircleImageView = view.findViewById(R.id.image1)
        val cardtext: TextView = view.findViewById(R.id.text1)
    }
    //定义接口回调
    interface OnCheckPassListener{
        fun onCheckPassed( string: String)
    }

    //定义接口变量
    var onCheckPassListener : OnCheckPassListener ?=null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item1,parent,false)
        val viewHolder = ViewHolder(view)
        viewHolder.itemView.setOnClickListener {
            val position : Int = viewHolder.adapterPosition

            //接口回调传参
                  onCheckPassListener?.onCheckPassed(cardList[position].name)
        }
        return viewHolder
    }

    override fun getItemCount() = cardList.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val card = cardList[position]
        holder.cardtext.text = card.name
        Glide.with(context).load(card.imgid).into(holder.cardimg)
    }


}