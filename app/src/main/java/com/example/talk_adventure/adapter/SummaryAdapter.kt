package com.example.talk_adventure.adapter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.talk_adventure.R

class SummaryAdapter(val context: Context, val cardList : List<Cards>,var flag : String)
    : RecyclerView.Adapter<SummaryAdapter.ViewHolder>(){
    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view){
        val cardimg : ImageView = view.findViewById(R.id.summaryimg)
        val cardtextc: TextView = view.findViewById(R.id.summaryc)
        val cardtexte : TextView = view.findViewById(R.id.summarye)
        val traslate : TextView = view.findViewById(R.id.sumtraslate)
    }


    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.summary_item,parent,false)
        val viewHolder = ViewHolder(view)
        var flag = false
        viewHolder.cardtextc.visibility = View.GONE

        viewHolder.traslate.setOnClickListener{
            flag = !flag
            if (flag){
                viewHolder.cardtextc.visibility = View.VISIBLE
            }else{
                viewHolder.cardtextc.visibility = View.GONE
            }

        }
        return viewHolder
    }

    override fun getItemCount() = cardList.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        var position1 = position%cardList.size
        val card = cardList[position1]
        holder.cardtextc.text = card.namec
        holder.cardtexte.text = card.namee
        if (flag == "ok"){
            //调缓存网络图片
            Glide.with(context)
                .load(card.imgid)
                .onlyRetrieveFromCache(true)
                .placeholder(R.drawable.loadtest)
                .error(R.drawable.failload)
                .into(holder.cardimg)
        }else{
          //  var path = loadBitmapFromFile(card.imgid)
            //调缓存拍照图片
            Glide.with(context)
                .load(card.imgid)
                .placeholder(R.drawable.loadtest)
                .error(R.drawable.failload)
                .into(holder.cardimg)
        }
    }
    /**
     * 根据文件路径获取 Bitmap 对象
     */
    fun loadBitmapFromFile(filePath: String): Bitmap? {
        return BitmapFactory.decodeFile(filePath)
    }
}