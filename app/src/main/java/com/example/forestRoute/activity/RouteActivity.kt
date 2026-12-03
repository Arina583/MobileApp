package com.example.forestRoute.activity

import android.content.Intent
import android.os.Bundle
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import com.example.forestRoute.R
import com.example.forestRoute.logic.Route

class RouteActivity: AppCompatActivity() {

    private lateinit var route: Route

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_route)

        //Кнопка для вызова справки
        findViewById<ImageButton>(R.id.btnHelp).setOnClickListener {
            startActivity(
                Intent(this, HelpActivity::class.java)
                    .putExtra(HelpActivity.EXTRA_HELP_FILE, "route.md")
            )
        }

        route = Route(this)

    }
}