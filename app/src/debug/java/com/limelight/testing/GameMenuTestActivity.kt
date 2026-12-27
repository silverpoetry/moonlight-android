package com.limelight.testing

import androidx.fragment.app.FragmentActivity
import com.limelight.ui.gamemenu.GameMenuHost
import com.limelight.ui.gamemenu.GameMenuHostProvider

/** Isolated window for instrumenting the real stream dialogs without starting a stream. */
class GameMenuTestActivity : FragmentActivity(), GameMenuHostProvider {
    lateinit var session: GameMenuHost
    override fun getGameMenuHost(): GameMenuHost = session
}
