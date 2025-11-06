package com.example.talk_adventure.adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.talk_adventure.R
import de.hdodenhof.circleimageview.CircleImageView

class ShowAdapter(val context: Context, val cardList : List<Word>)
    : RecyclerView.Adapter<ShowAdapter.ViewHolder>(){
    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view){
        val cardtext: TextView = view.findViewById(R.id.worldsitem)
    }
    //定义接口回调
    interface OnCheckPassListener{
        fun onCheckPassed( string: String)
    }

    //定义接口变量
    var onCheckPassListener : OnCheckPassListener ?=null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item_purecy,parent,false)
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
    }
}