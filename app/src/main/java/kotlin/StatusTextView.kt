package com.google.mlkit.samples.vision.digitalink.kotlin

import android.content.Context
import android.content.Intent
import androidx.appcompat.widget.AppCompatTextView
import android.util.AttributeSet
import android.view.ViewTreeObserver.OnDrawListener
import androidx.core.content.ContextCompat.startActivity
import com.example.talk_adventure.MyApplication
import com.example.talk_adventure.ui.fragment1.CustomCardActivity
import com.google.mlkit.samples.vision.digitalink.kotlin.StrokeManager.StatusChangedListener

/**
 * Status bar for the test app.
 *
 *
 * It is updated upon status changes announced by the StrokeManager.
 */
class StatusTextView : AppCompatTextView, StatusChangedListener {
  private var strokeManager: StrokeManager? = null

  constructor(context: Context) : super(context) {}
  constructor(context: Context?, attributeSet: AttributeSet?) : super(
    context!!,
    attributeSet
  ) {
  }
  //定义接口回调
  interface OndrawPassListener{
    fun ondrawPassed(string: String)
  }
  //接口变量
  var ondrawPassListener : OndrawPassListener ?=null

  override fun onStatusChanged() {
    var text = strokeManager!!.status!!.split(":").last()
    when(text){
      "chase" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "hatch" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "eat" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "cook" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "buy" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "perform" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "watch" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "travel" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "explore" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
      "collect" ->{
        ondrawPassListener?.ondrawPassed(text)
      }
    }

    this.text = strokeManager!!.status

  }

  fun setStrokeManager(strokeManager: StrokeManager?) {
    this.strokeManager = strokeManager
  }
}
