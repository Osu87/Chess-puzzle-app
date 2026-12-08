package io.github.osu87.chesspuzzles

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.osu87.chesspuzzles.ui.BoardDemoScreen
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ChessPuzzlesTheme {
                // The board on its own, to try by hand, until the puzzle screen exists.
                BoardDemoScreen()
            }
        }
    }
}
