package com.example.talk_adventure.ui.fragment3

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.example.talk_adventure.MainActivity
import com.example.talk_adventure.R
import de.hdodenhof.circleimageview.CircleImageView

class FixActivity : AppCompatActivity() {
    lateinit var return3 : ImageButton
    lateinit var imagefix :CircleImageView
    lateinit var textufix : EditText
    lateinit var textmfix : EditText
    lateinit var imagetext : TextView
    lateinit var confirm : ImageButton
    var text1 =""
    var text2 =""
    var okk= 2
     lateinit var imagepath : Uri
    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_fix)
        return3 = findViewById(R.id.return3)
        imagefix = findViewById(R.id.imagefix)
        textmfix = findViewById(R.id.usermotto)
        textufix = findViewById(R.id.username)
        imagetext = findViewById(R.id.changeimg)
        confirm = findViewById(R.id.confirm)
        confirm.setOnClickListener {
            text1 = textufix.text.toString()
            text2 = textmfix.text.toString()
            var intent = Intent(this,MainActivity::class.java)
            intent.putExtra("flag",1)
            intent.putExtra("data","$text1*$text2")
            intent.putExtra("image",imagepath)
            Toast.makeText(this,"修改成功！",Toast.LENGTH_SHORT).show()
            startActivity(intent)
        }
        return3.setOnClickListener {
            var intent = Intent(this,MainActivity::class.java)
            intent.putExtra("flag",1)
            startActivity(intent)
            //切换第三张碎片

        }
        imagetext.setOnClickListener {
            //从相册中修改
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            //指定只显示图片
            // 启动图片选择器，只允许选择图片
            intent.type ="image/*"
            startActivityForResult(intent,okk)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when(requestCode){
            okk->{
             //   Log.d("Main55","ni好")
                if (resultCode == RESULT_OK && data != null){
                        val uri = data.data
                        // 使用Glide加载图片到CircleImageView
                        Glide.with(this)
                            .load(uri)
                            .into(imagefix);
                           imagepath = uri!!

                    }
                }
            }
    }
}