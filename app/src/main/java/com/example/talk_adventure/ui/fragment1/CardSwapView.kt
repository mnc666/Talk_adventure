package com.example.talk_adventure.ui.fragment1

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.animation.addListener
import java.util.Collections

//自定义单词排序类
class CardSwapView(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {
    // 卡片数据
    private val cards = mutableListOf<View>()
    //卡片索引
    private val cardPositions = mutableListOf<Int>()
    // 定义一个动态数组 MutableList,记录索引
    val mutableNumbers = mutableListOf<Int>()

    // 选中状态管理
    private var firstSelectedIndex = -1
    private var secondSelectedIndex = -1

    // 动画参数
    private val animationDuration = 300L
    private val selectedColor = Color.parseColor("#FFD700")
    private val normalColor = Color.parseColor("#f5dccd")
    //记录随机生成的单词
   lateinit var str : String
   //传人的字符串
    lateinit var crstr : String
    //初始化
    init {
        // 初始化示例卡片（可根据需要动态添加）
        //listOf("d", "e", "s", "k").forEach { addCard(it) }
    }

    //定义接口回调
    interface OnCheckPassListener{
        fun onCheckPassed()
    }
    //定义接口变量
    var onCheckPassListener : OnCheckPassListener ?=null
    //传人字符串打乱
    fun shuffleString(input: String): List<Char> {
        crstr = input
        // 将字符串转换为可变字符列表
        val charList = input.toMutableList()
        // 随机打乱列表中的字符顺序
        charList.shuffle()
        //拼接字符串
       str = charList.joinToString(separator = "")
        //防止打乱的单词与传入的单词一样
        if (crstr == str){
            // 将字符串转换为可变字符列表
            val charList = input.toMutableList()
            // 随机打乱列表中的字符顺序
            charList.shuffle()
            //拼接字符串
            str = charList.joinToString(separator = "")
        }
        return charList
    }





    //添加卡片
    fun addCard(text: String) {
        val card = createCard(text)
        addView(card)
        cards.add(card)
        cardPositions.add(cards.size - 1)
    }
    // dp转换函数，将dp转换为px
    private fun dpToPx(dp: Float): Float {
        return dp * context.resources.displayMetrics.density
    }

    private fun createCard(text: String): View {
        return TextView(context).apply {
            // 卡片大小与卡片边距
            layoutParams = ViewGroup.MarginLayoutParams(200, 200).apply {
                setMargins(16, 16, 16, 16)
            }
            // 文本居中（水平和垂直方向）
            gravity = Gravity.CENTER
            textSize = 24f
            setTextColor(Color.BLACK)
            this.text = text
            // 禁用默认字体内边距，方便精确控制
            includeFontPadding = false
            // 添加顶部内边距，下面示例中设置为 10dp，其它方向内边距为0
            setPadding(0, dpToPx(10f).toInt(), 0, 0)
            val cornerRadius = dpToPx(8f)               // 可根据需求调整圆角半径
            val drawable = GradientDrawable().apply {
                setColor(normalColor)
                this.cornerRadius = cornerRadius //设置圆角
            }
            background = drawable
            setOnClickListener {
                // 根据卡片索引来管理选中状态
                handleCardClick(indexOfChild(it))
            }
        }
    }
    private fun handleCardClick(clickedIndex: Int) {
        if (firstSelectedIndex == -1) {
            // 第一次选中
            firstSelectedIndex = clickedIndex
            updateCardAppearance(clickedIndex, selected = true)
        } else if (secondSelectedIndex == -1 && clickedIndex != firstSelectedIndex) {
            // 第二次选中且不是同一个卡片
            secondSelectedIndex = clickedIndex
            updateCardAppearance(clickedIndex, selected = true)
            swapCardsWithAnimation()
        } else {
            // 取消选中
            clearSelection()
        }
    }

    private fun swapCardsWithAnimation() {
        //检查选中状态
        if (firstSelectedIndex == -1 || secondSelectedIndex == -1) return

        val card1 = cards[firstSelectedIndex]
        val card2 = cards[secondSelectedIndex]

        // 记录初始位置
        val startX1 = card1.x
        val startY1 = card1.y
        val startX2 = card2.x
        val startY2 = card2.y

        // 创建动画
        //使用 ValueAnimator 创建一个从 0f 到 1f 的动画。
        // 动画过程中，每帧根据进度（progress）计算卡片的新位置，使得两个卡片平滑地交换位置
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = animationDuration
            addUpdateListener { animation ->
                val progress = animation.animatedValue as Float
                card1.x = startX1 + (startX2 - startX1) * progress
                card1.y = startY1 + (startY2 - startY1) * progress
                card2.x = startX2 + (startX1 - startX2) * progress
                card2.y = startY2 + (startY1 - startY2) * progress
            }
            addListener(onEnd = {
                // 交换位置索引
                // Log.d("Main5","$firstSelectedIndex , $secondSelectedIndex")
                Collections.swap(cardPositions, firstSelectedIndex, secondSelectedIndex)
                //检测是否通过
                check()
                //重置选中状态
                clearSelection()
            })
        }
        animator.start()
    }
    fun check() {
        var a : String  = ""
        //每次调用先清空索引数组
        if(mutableNumbers.isNotEmpty()){
            mutableNumbers.clear()
        }
        cards.forEachIndexed{index,child->
            var position :Int  = cardPositions[index]
            mutableNumbers.add(position)
        }
        var text : String  = rearrange(crstr,mutableNumbers)
        Log.d("Main5","$str = $text")
        if (text == str){
            //检测通过，回调
            onCheckPassListener?.onCheckPassed()
            Log.d("Main5","通关了！")
        }
    }
    //根据索引，组装字符串
    fun rearrange(str: String, indices: List<Int>): String {
        val sb = StringBuilder()
        for (i in indices) {
            // 如果索引无效可以选择抛出异常或其他处理方式
            if (i in str.indices) {
                sb.append(str[i])
            } else {
                throw IndexOutOfBoundsException("索引 $i 超出字符串长度 ${str.length}")
            }
        }
        return sb.toString()
    }

    private fun updateCardAppearance(index: Int, selected: Boolean) {
        if (selected){
            // 创建带圆角和绿色边框的背景
            val borderWidth = dpToPx(3f).toInt()      // 边框宽度 3dp
            val cornerRadius = dpToPx(8f)               // 可根据需求调整圆角半径
            val drawable = GradientDrawable().apply {
                setColor(selectedColor)                  // 设置背景颜色
                this.cornerRadius = cornerRadius
                //Color.parseColor("#fff59d")将字符串颜色转换为对应的颜色值
                setStroke(borderWidth, Color.parseColor("#fff59d"))    // 设置边框宽度和颜色
            }
            cards[index].background = drawable
        }else{
            val cornerRadius = dpToPx(8f)               // 可根据需求调整圆角半径
            val drawable = GradientDrawable().apply {
                setColor(normalColor)
                this.cornerRadius = cornerRadius //设置圆角
            }
            cards[index].background = drawable
        }
    }

    private fun clearSelection() {
        if(secondSelectedIndex == -1){
            updateCardAppearance(firstSelectedIndex, false)
        }else{
            updateCardAppearance(firstSelectedIndex, false)
            updateCardAppearance(secondSelectedIndex, false)
        }
        firstSelectedIndex = -1
        secondSelectedIndex = -1
    }

    //根据子视图数量计算所需宽度和高度
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        //假定每张卡片宽度为 200，加上左右边距（32 像素），宽度按子视图数量累加；高度则固定为 200 加上边距。
        val desiredWidth = paddingLeft + paddingRight + (210 + 32) * childCount
        val desiredHeight = paddingTop + paddingBottom + 200 + 32
        //调用 setMeasuredDimension 将计算结果传递给父容器。
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    //定义了卡片在屏幕上的具体位置
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        //起始横坐标为 paddingLeft，纵坐标为 paddingTop
        val startX = paddingLeft
        var currentX = startX //横坐标要改变，设置当前坐标，每次获取改变
        val startY = paddingTop
        //遍历每个卡片，通过 cardPositions 中记录的索引来确定卡片的水平位置
        cards.forEachIndexed { index, child ->
            val position = cardPositions[index]
            Log.d("Maino3","lll$position")
            val left = currentX + position * (200 + 32)
            val top = startY
            //设置显示区域
            child.layout(left, top, left + 200, top + 200)
            //边距
            currentX += 16
        }
    }

}