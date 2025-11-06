package com.example.talk_adventure.ui.fragment1

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.R
import com.example.talk_adventure.tool.PlayerService
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AugmentedImageNode
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode


class CamerRgFragment : Fragment(R.layout.fragment_camer_rg) {
    lateinit var sceneView: ARSceneView
    lateinit var cameraword: Cameraword
    lateinit var return1: ImageButton
    lateinit var go: ImageButton
    lateinit var value : String
    lateinit var wordc : TextView
    lateinit var worde : TextView
    lateinit var play : ImageButton
    var str = ""

    val augmentedImageNodes = mutableListOf<AugmentedImageNode>()
    private val fixedModelDistance = 0.9f // 模型距离摄像头的距离（单位：米）

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        cameraword = Cameraword()
        //从activity2获取值
        value = arguments?.getString("key1").toString()
        str = value
        //用split截取字符串，"models/apple.glb" -> "apple"
        str = str.split("/").last()
        str = str.split(".")[0]



        sceneView = view.findViewById(R.id.sceneView)
        return1 = view.findViewById(R.id.return1)
        go = view.findViewById(R.id.go)
        wordc = view.findViewById(R.id.wordc)
        worde = view.findViewById(R.id.worde)
        play = view.findViewById(R.id.wordvoice)
        worde.text = str
        wordc.text = translate(str)
        play.setOnClickListener{
            player(str)
        }
        sceneView.configureSession { session, config ->
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
            Config.FocusMode.AUTO // 添加自动对焦
            // Config.InstantPlacementMode.DISABLED//禁用即时放置。即使设备没有平面或表面，虚拟物体也无法被放置。
            Config.InstantPlacementMode.LOCAL_Y_UP//启用即时放置，物体会被放置在一个假定的平面上，假设设备的 Y 轴始终朝上。
        }

        sceneView.onSessionCreated = { session ->
            val modelLoader = ModelLoader(sceneView.engine, requireContext())
            sceneView.addChildNode(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance(
                        assetFileLocation =value?: "models/apple.glb"
                    ),
                    scaleToUnits = 0.08f,  //将模型的大小缩放到原始的 15%。
                    centerOrigin = Position(0f, 0f, -fixedModelDistance),
                )
            )
        }

        go.setOnClickListener {
            startActivity(Intent(MyApplication.context, ExploreActivity::class.java).putExtra("word1",value))
        }
        return1.setOnClickListener {
            /*
            //fragmnt3跳转fragmnt1,碎片之间的跳转
            parentFragmentManager.beginTransaction()
                .replace(R.id.containerFragment, Fragment1())
                .addToBackStack(null)
                .commit()

             */
            //用split截取字符串，"models/apple.glb" -> "apple"
            value = value.split("/").last()
            value = value.split(".")[0]
            startActivity(Intent(MyApplication.context, Cameraword::class.java).putExtra("indexname1",value))

        }
    }
    fun translate(string: String) : String{
        var str = ""
        when(string){
            "dog" -> str = "狗"
            "bird" -> str = "鸟"
            "desk" -> str = "桌子"
            "candy" -> str = "糖果"
            "noodle" -> str = "面条"
            "milk" -> str = "牛奶"
            "bread" -> str = "面包"
            "bee" -> str = "蜜蜂"
            "fish" -> str = "鱼"
            "cake" -> str = "蛋糕"
            "chick" -> str = "小鸡"
        }
        return  str
    }
    fun player(str: String){
        when (str) {
            "dog" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.dog
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }
            "chick" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.chick
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }

            "bird" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.bird
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }

            "bee" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.bee
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }

            "candy" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.candy
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }
            "noodle" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.noodle
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }

            "milk" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.milk
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }

            "bread" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.bread
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }

            "flower" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.flower
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }
            "fish" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.fish
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }

            "cake" -> {
                var intent =
                    Intent(MyApplication.context, PlayerService::class.java).putExtra(
                        "audio_path",
                        R.raw.cake
                    ) // 设置音频URL}
                MyApplication.context.startService(intent)
            }
        }
    }
}