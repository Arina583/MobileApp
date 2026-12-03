package com.example.forestRoute.logic

import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import com.example.forestRoute.R

class Cloudy(private val activity: AppCompatActivity) {
    init {
        activity.findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            backMap()
        }
    }
    private fun backMap() {
        activity.finish()
    }
}