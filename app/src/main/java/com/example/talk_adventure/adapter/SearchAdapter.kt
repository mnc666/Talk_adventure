package com.example.talk_adventure.adapter

import android.content.Context
import android.content.Intent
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

class SearchAdapter(val context: Context, val cardList : List<Cards>)
    : RecyclerView.Adapter<SearchAdapter.ViewHolder>(){
    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view){
        val cardimg : ImageView = view.findViewById(R.id.summaryimgs)
        val cardtextc: TextView = view.findViewById(R.id.summarycs)
        val cardtexte : TextView = view.findViewById(R.id.summaryes)
        val traslate : TextView = view.findViewById(R.id.sumtraslates)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.search_item,parent,false)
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
            intent.putExtra("database","search")
            MyApplication.context.startActivity(intent)
        }
        return viewHolder
    }

    override fun getItemCount() = cardList.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        var position1 = position%cardList.size
        val card = cardList[position1]
        holder.cardtextc.text = card.namec
        holder.cardtexte.text = card.namee
        Glide.with(context)
            .load(card.imgid)
            .onlyRetrieveFromCache(true)
            .placeholder(R.drawable.loadtest)
            .error(R.drawable.failload)
            .into(holder.cardimg)
    }
}