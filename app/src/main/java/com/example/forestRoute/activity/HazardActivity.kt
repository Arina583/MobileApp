package com.example.forestRoute.activity

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.forestRoute.R
import com.example.forestRoute.logic.Hazard

class HazardActivity: AppCompatActivity() {

    private lateinit var hazard: Hazard

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_hazard)

        hazard = Hazard(this)

    }
}