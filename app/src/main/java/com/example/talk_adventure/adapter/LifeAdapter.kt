package com.example.talk_adventure.adapter

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.ui.fragment3.SummaryActivity

class LifeAdapter(val context: Context, val cardList : List<Cards>)
    : RecyclerView.Adapter<LifeAdapter.ViewHolder>(){
    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view){
        val cardimg : ImageView = view.findViewById(R.id.summaryimgl)
        val cardtextc: TextView = view.findViewById(R.id.summarycl)
        val cardtexte : TextView = view.findViewById(R.id.summaryel)
        val traslate : TextView = view.findViewById(R.id.sumtraslatel)
    }


    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.life_item,parent,false)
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
        viewHolder.itemView.setOnClickListener{
            var intent = Intent(MyApplication.context, SummaryActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.putExtra("database","life")
            MyApplication.context.startActivity(intent)
        }
        return viewHolder
    }

    override fun getItemCount() = cardList.size

    @SuppressLint("SuspiciousIndentation")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        var position1 = position%cardList.size
        val card = cardList[position1]
        holder.cardtextc.text = card.namec
        holder.cardtexte.text = card.namee
        //var path : Bitmap? = loadBitmapFromFile(card.imgid)
       // Log.d("Mainoo5","sdbokk_$path")
            //调缓存网络图片
            Glide.with(context)
                .load(card.imgid)
                .placeholder(R.drawable.loadtest)
                .error(R.drawable.failload)
                .into(holder.cardimg)
    }
    /**
     * 根据文件路径获取 Bitmap 对象
     */
    fun loadBitmapFromFile(filePath: String): Bitmap? {
        return BitmapFactory.decodeFile(filePath)
    }

}