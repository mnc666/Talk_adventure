package com.example.talk_adventure.ui.fragment1

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.airbnb.lottie.Lottie
import com.airbnb.lottie.LottieAnimationView
import com.example.talk_adventure.MyApplication.Companion.context
import com.example.talk_adventure.R
import com.example.talk_adventure.adapter.Card
import com.example.talk_adventure.adapter.Word1Adapter
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

class Cameraword : AppCompatActivity() {
    private companion object {
        private const val CAMERA_PERMISSION_REQUEST_CODE = 1
    }
    val takephoto = 1
    lateinit var imageuri : Uri
    lateinit var outputImage : File
    lateinit var  takephotobt : LottieAnimationView
    lateinit var word : TextView
    lateinit var name : String
    lateinit var name1 :String
    lateinit var recyclerView: RecyclerView
    lateinit var wordshow : RelativeLayout
    lateinit var blankboard : ImageView
    val cardlist = ArrayList<Card>()

    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        //撑满全屏
        enableEdgeToEdge()
        //解决横屏黑色边缘的问题
        var  attributes = getWindow().getAttributes();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attributes);
        }
        setContentView(R.layout.activity_cameraword)
        takephotobt = findViewById(R.id.takephoto)
        word = findViewById(R.id.word)
        recyclerView = findViewById(R.id.recyview)
        wordshow = findViewById(R.id.wordshow)
        blankboard = findViewById(R.id.blackboard)
        //先隐藏部分视图
        blankboard.visibility = View.GONE
        takephotobt.visibility = View.GONE
        word.visibility = View.GONE
        //弹窗
        showCustomDialog1("选择一个你喜欢的单词！")

        init() //初始化数据
        val layoutManager = LinearLayoutManager(this)
        layoutManager.orientation = LinearLayoutManager.HORIZONTAL
        recyclerView.layoutManager = layoutManager
        val adapter = context?.let {Word1Adapter(it,cardlist) }
        recyclerView.adapter = adapter
        name = ""
        adapter?.onCheckPassListener = object : Word1Adapter.OnCheckPassListener{
            override fun onCheckPassed(string: String) {
                //监听选择单词后，处理视图
                blankboard.visibility = View.VISIBLE
                takephotobt.visibility = View.VISIBLE
                recyclerView.visibility = View.GONE
                word.visibility = View.VISIBLE
                //提示框
                showCustomDialog("探索","用字母卡片拼装黑板上的单词或者书写该单词，拍照识别！")
                //选择的单词
                name = string
                //切主线程更新ui
                runOnUiThread {
                    word.text = name
                }
            }
        }
          //返回时显示其值
        name1 = intent.getStringExtra("indexname1").toString()
        when(name1){
            "dog" -> {
                word.text = name1
            }
            "flower" -> {
                word.text = name1
            }
            "fish" -> {
                word.text = name1
            }
            "cake" -> {
                word.text = name1
            }
            "candy" -> {
                word.text = name1
            }
            "check" -> {
                word.text = name1
            }
            "desk" -> {
                word.text = name1
            }
            "noodle" -> {
                word.text = name1
            }
            "milk" -> {
                word.text = name1
            }
            "bread" -> {
                word.text = name1
            }
        }

        //请求相机权限
        if (ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(android.Manifest.permission.CAMERA),
                CAMERA_PERMISSION_REQUEST_CODE
            )
        }
        takephotobt.setAnimation(R.raw.takephoto)
        takephotobt.playAnimation()
        takephotobt.loop(true)
        takephotobt.setOnClickListener{
            //创建File 对象，用于存储拍照后的对象
            outputImage = File(externalCacheDir , "output_image1.jpg")
            if (outputImage.exists()){
                outputImage.delete()
            }
            outputImage.createNewFile()
            imageuri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N){
                FileProvider.getUriForFile(this,
                    "com.example.talk_adventure.fileprovider",outputImage)
            }else{
                Uri.fromFile(outputImage)
            }
            //启动照相机
            val intent = Intent("android.media.action.IMAGE_CAPTURE")
            intent.putExtra(MediaStore.EXTRA_OUTPUT,imageuri)
            startActivityForResult(intent,takephoto)
        }
    }

    fun init(){
        cardlist.add(Card("dog",R.drawable.wordbg))
        cardlist.add(Card("chick",R.drawable.wordbg))
        cardlist.add(Card("bird",R.drawable.wordbg))
        cardlist.add(Card("bee",R.drawable.wordbg))
        cardlist.add(Card("fish",R.drawable.wordbg))
        cardlist.add(Card("cake",R.drawable.wordbg))
            cardlist.add(Card("candy",R.drawable.wordbg))
            cardlist.add(Card("desk",R.drawable.wordbg))
            cardlist.add(Card("noodle",R.drawable.wordbg))
            cardlist.add(Card("milk",R.drawable.wordbg))
    }

    @SuppressLint("SuspiciousIndentation")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when(requestCode){
            takephoto->
                if (resultCode == Activity.RESULT_OK){
                    //将拍摄照片显示出来
                    val bitmap = BitmapFactory.decodeStream(
                        contentResolver.openInputStream(imageuri))
                    recognizeText(rotateIfRequired(bitmap))
                   // imageview.setImageBitmap(rotateIfRequired(bitmap))
                }
        }
    }

    private fun rotateIfRequired(bitmap: Bitmap): Bitmap {
        val exif = ExifInterface(outputImage.path)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL)
        return when(orientation){
            ExifInterface.ORIENTATION_ROTATE_90-> rotateBitmap(bitmap,90)
            ExifInterface.ORIENTATION_ROTATE_180-> rotateBitmap(bitmap,180)
            ExifInterface.ORIENTATION_ROTATE_270-> rotateBitmap(bitmap,270)
            else -> bitmap
        }
    }

    private fun rotateBitmap(bitmap: Bitmap, degree: Int) : Bitmap {
        val matrix = Matrix()
        matrix.postRotate(degree.toFloat())
        val rotatedBitmap = Bitmap.createBitmap(bitmap,0,0,
            bitmap.width,bitmap.height,matrix,true)
        bitmap.recycle() //将不需要的对象回收
        return rotatedBitmap
    }

    //识别图像的方法
    private fun recognizeText(bitmap: Bitmap){
        //bitmap参数为拍照图片转化好的数据类型
        val recognizer : TextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        //转化为模型需要数据类型inputimage
        val inputImage = InputImage.fromBitmap(bitmap,0)
        //调用模型识别方法和获取数据
        recognizer.process(inputImage)
            .addOnSuccessListener {
                    visionText ->
                var recognizedText = visionText.text
                recognizedText = recognizedText.toLowerCase() //转化为小写字母
                Log.d("Recognized Text",recognizedText) //输出识别的文本
                if (calculateSimilarity("$recognizedText","dog")> 65.0){
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index","1"))
                }else if (calculateSimilarity("$recognizedText","chick")>= 65.0){
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index","2"))
                }else if (calculateSimilarity("$recognizedText","bird")>= 65.0){
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index","3"))
                }else if (calculateSimilarity("$recognizedText","candy")>= 65.0) {
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index", "4"))
                }else if (calculateSimilarity("$recognizedText","bee")>= 65.0) {
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index", "5"))
                }else if (calculateSimilarity("$recognizedText","milk")>= 65.0) {
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index", "6"))
                }else if (calculateSimilarity("$recognizedText","bread")>= 65.0) {
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index", "7"))
                }else if (calculateSimilarity("$recognizedText","noodle")>= 65.0) {
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index", "8"))
                }else if (calculateSimilarity("$recognizedText","fish")>= 65.0) {
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index", "9"))
                }else if (calculateSimilarity("$recognizedText","cake")>= 65.0) {
                    startActivity(Intent(this, CameraRgActivity::class.java).putExtra("index", "10"))
                }
            //    textview.text = recognizedText
                //遍历每个识别的文本块
                for(block in visionText.textBlocks){
                    val blockText = block.text
                    Log.d("Block Text",blockText)
                }

            }
            .addOnFailureListener{
                    e->
                Log.d("Text Recognition","Erro : ${e.message}")

            }
    }
    //计算两个单词的相识度
    fun calculateSimilarity(word1: String, word2: String): Double {
        // 记录word1中包含在word2中的字母数量
        var matchingLetters = 0
       if (word2.length ==0 || word1.length ==0)return 0.00

        // 遍历word1中的每个字符，检查是否出现在word2中
        for (ch in word1) {
            if (word2.indexOf(ch) >= 0) {
                matchingLetters++
            }
        }
        // 根据匹配的字母数量计算相似度百分比
        val similarity = (matchingLetters.toDouble() / word1.length) * 100
        //判断前后字母是否相同
        if ((word1[0] == word2[0] )||( word1[word1.length-1] == word2[word2.length-1])){
            return similarity
        }
        //Log.d("Main3","$similarity")
        return similarity -40.0
    }
    //提示框
    private fun showCustomDialog(title: String , content : String  ) {
        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog, null)
        dialog.setContentView(dialogView)

        // 设置弹窗属性
        dialog.setCancelable(false) // 点击外部是否关闭
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        // 获取视图中的控件并设置功能
        val dialogTitle: TextView = dialogView.findViewById(R.id.dialog_title)
        val dialogMessage: TextView = dialogView.findViewById(R.id.dialog_message)
        val dialogButton: LottieAnimationView = dialogView.findViewById(R.id.dialog_button)

        dialogTitle.text = title
        dialogMessage.text = content
        dialogButton.setAnimation(R.raw.exploretext)
        dialogButton.loop(true)
        dialogButton.playAnimation()
        dialogButton.setOnClickListener {
            dialog.dismiss() // 关闭弹窗
        }
        // 显示 Dialog

        dialog.show()
    }
    //提示框
    @SuppressLint("MissingInflatedId")
    private fun showCustomDialog1(content : String  ) {
        // 创建 Dialog
        val dialog = Dialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog4, null)
        dialog.setContentView(dialogView)

        // 设置弹窗属性
        dialog.setCancelable(false) // 点击外部是否关闭
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        // 获取视图中的控件并设置功能
        val dialogMessage: TextView = dialogView.findViewById(R.id.dialog_content1)
        val dialogButton: LottieAnimationView = dialogView.findViewById(R.id.dialog_button1)

        dialogMessage.text = content
        dialogButton.setAnimation(R.raw.balloon)
        dialogButton.loop(true)
        dialogButton.playAnimation()
        dialogButton.setOnClickListener {
            dialog.dismiss() // 关闭弹窗
        }
        // 显示 Dialog

        dialog.show()
    }
}