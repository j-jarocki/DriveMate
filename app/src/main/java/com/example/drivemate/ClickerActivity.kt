package com.example.drivemate

import android.os.Bundle
import android.view.View
import android.view.Gravity
import android.app.Dialog
import android.view.WindowManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.widget.LinearLayout
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

class ClickerActivity : AppCompatActivity() {

    private data class CarSpec(
        val nameRes: Int,
        val artPrefix: String,
        val basePower: Int,
        val cashCost: Long,
        val repCost: Int
    )

    private val cars = listOf(
        CarSpec(R.string.clicker_car_beater, "beater", 80, 0L, 0),
        CarSpec(R.string.clicker_car_street, "midnight_executive", 145, 4_500L, 120),
        CarSpec(R.string.clicker_car_wangan, "aurora_coupe", 230, 35_000L, 600),
        CarSpec(R.string.clicker_car_lancer, "chaser_gt", 360, 180_000L, 2_500),
        CarSpec(R.string.clicker_car_apex, "apex_prototype", 520, 900_000L, 8_000)
    )

    private var cash = 250L
    private var rep = 0
    private var activeCar = 0
    private val owned = booleanArrayOf(true, false, false, false, false)
    private val engineLevels = IntArray(5) { 1 }
    private val ecuLevels = IntArray(5) { 1 }
    private val turboLevels = IntArray(5) { 0 }
    private val nosLevels = IntArray(5) { 0 }
    private val bodyStages = IntArray(5) { 0 }
    private val coolingLevels = IntArray(5) { 0 }

    private var engineOn = true
    private var throttleHeld = false
    private var lastRevAt = 0L
    private var overheated = false
    private var temperature = 42.0
    private var rpm = 900
    private var nosUntil = 0L
    private var nosCooldownUntil = 0L
    private var raidState = 0 // 0=none, 1=warning, 2=patrol still nearby
    private var raidDeadline = 0L
    private var patrolEnd = 0L
    private var nextRaidAt = 0L
    private var statusMessage = 0
    private var repProgress = 0L
    private var lastClickEarned = 0L
    private var lastThrottleTapAt = 0L
    private var launchChallengeActive = false
    private var launchChallengeEndsAt = 0L
    private var launchChallengeTaps = 0
    private var launchChallengeCooldownUntil = 0L
    private var launchChallengeResultText = ""
    private var launchChallengeResultUntil = 0L
    private var launchChallengeLevel = 1
    private var challengeWins = 0
    private var challengeLosses = 0
    private var totalThrottleTaps = 0L
    private var totalEarnedCash = 0L
    private var raidsSurvived = 0
    private var raidsFailed = 0
    private var briefcaseCount = 0
    private var briefcaseRaidPending = false
    private var briefcaseLastRisk = false
    private var briefcaseRaidTriggered = false
    private var briefcaseRaidAt = 0L
    private var briefcaseRaidWindowEndsAt = 0L
    private var briefcaseCooldownUntil = 0L
    private var nextBriefcaseOfferAt = 0L
    private var briefcaseOfferDialogShowing = false
    private var loop: Job? = null
    private var raidDialog: Dialog? = null
    private var raidDialogText: TextView? = null

    private lateinit var cashText: TextView
    private lateinit var repText: TextView
    private lateinit var rankText: TextView
    private lateinit var carNameText: TextView
    private lateinit var stageText: TextView
    private lateinit var carImage: ImageView
    private lateinit var powerText: TextView
    private lateinit var rpmText: TextView
    private lateinit var rpmProgress: ProgressBar
    private lateinit var nosChargeProgress: ProgressBar
    private lateinit var tempText: TextView
    private lateinit var eventText: TextView
    private lateinit var throttleButton: Button
    private lateinit var engineButton: Button
    private lateinit var nosButton: Button
    private lateinit var engineUpgradeButton: Button
    private lateinit var ecuUpgradeButton: Button
    private lateinit var turboUpgradeButton: Button
    private lateinit var nosUpgradeButton: Button
    private lateinit var bodykitUpgradeButton: Button
    private lateinit var coolingUpgradeButton: Button
    private lateinit var nextCarButton: Button
    private lateinit var switchCarButton: Button
    private lateinit var eventChallengeButton: Button
    private lateinit var eventProgressBar: ProgressBar
    private lateinit var briefcaseButton: Button
    private lateinit var briefcaseStatusText: TextView
    private lateinit var statsText: TextView
    private lateinit var artMissingText: TextView
    private lateinit var navGarage: Button
    private lateinit var navTuning: Button
    private lateinit var navEvent: Button
    private lateinit var navStats: Button
    private lateinit var garagePanel: View
    private lateinit var tuningPanel: View
    private lateinit var eventPanel: View
    private lateinit var statsPanel: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_clicker)
        bindViews()
        loadState()
        val now = System.currentTimeMillis()
        nextRaidAt = getSharedPreferences("clicker_v2", MODE_PRIVATE)
            .getLong("next_raid_at", now + randomRaidDelay()).takeIf { it > now } ?: (now + randomRaidDelay())
        nextBriefcaseOfferAt = getSharedPreferences("clicker_v2", MODE_PRIVATE)
            .getLong("next_briefcase_offer_at", now + Random.nextLong(240_000L, 480_001L))
        if (briefcaseRaidPending && briefcaseRaidWindowEndsAt <= now) {
            briefcaseRaidPending = false
            briefcaseRaidAt = 0L
        }
        setupActions()
        showTab(0)
        render()
    }

    private fun bindViews() {
        cashText = findViewById(R.id.cashText)
        repText = findViewById(R.id.repText)
        rankText = findViewById(R.id.rankText)
        carNameText = findViewById(R.id.carNameText)
        stageText = findViewById(R.id.stageText)
        carImage = findViewById(R.id.carImage)
        powerText = findViewById(R.id.powerText)
        rpmText = findViewById(R.id.rpmText)
        rpmProgress = findViewById(R.id.rpmProgress)
        nosChargeProgress = findViewById(R.id.nosChargeProgress)
        tempText = findViewById(R.id.tempText)
        eventText = findViewById(R.id.eventText)
        throttleButton = findViewById(R.id.throttleButton)
        engineButton = findViewById(R.id.engineButton)
        nosButton = findViewById(R.id.nosButton)
        engineUpgradeButton = findViewById(R.id.engineUpgradeButton)
        ecuUpgradeButton = findViewById(R.id.ecuUpgradeButton)
        turboUpgradeButton = findViewById(R.id.turboUpgradeButton)
        nosUpgradeButton = findViewById(R.id.nosUpgradeButton)
        bodykitUpgradeButton = findViewById(R.id.bodykitUpgradeButton)
        coolingUpgradeButton = findViewById(R.id.coolingUpgradeButton)
        nextCarButton = findViewById(R.id.nextCarButton)
        switchCarButton = findViewById(R.id.switchCarButton)
        eventChallengeButton = findViewById(R.id.eventChallengeButton)
        eventProgressBar = findViewById(R.id.eventProgressBar)
        briefcaseButton = findViewById(R.id.briefcaseButton)
        briefcaseStatusText = findViewById(R.id.briefcaseStatusText)
        statsText = findViewById(R.id.statsText)
        artMissingText = findViewById(R.id.artMissingText)
        navGarage = findViewById(R.id.navGarage)
        navTuning = findViewById(R.id.navTuning)
        navEvent = findViewById(R.id.navEvent)
        navStats = findViewById(R.id.navStats)
        garagePanel = findViewById(R.id.garagePanel)
        tuningPanel = findViewById(R.id.tuningPanel)
        eventPanel = findViewById(R.id.eventPanel)
        statsPanel = findViewById(R.id.statsPanel)
    }

    private fun setupActions() {
        throttleButton.setOnClickListener { earnFromClick() }
        eventChallengeButton.setOnClickListener { startLaunchChallenge() }
        briefcaseButton.visibility = View.GONE
        briefcaseStatusText.visibility = View.GONE
        navGarage.setOnClickListener { showTab(0) }
        navTuning.setOnClickListener { showTab(1) }
        navEvent.setOnClickListener { showTab(2) }
        navStats.setOnClickListener { showTab(3) }
        engineButton.setOnClickListener {
            if (raidState == 2 || (raidState == 1 && !engineOn)) {
                toast(R.string.ug_wait_patrol)
                return@setOnClickListener
            }
            if (engineOn) {
                engineOn = false
                throttleHeld = false
                lastRevAt = 0L
                rpm = 0
            } else if (!overheated) {
                engineOn = true
                lastRevAt = 0L
                rpm = 900
            } else {
                toast(R.string.ug_overheat)
            }
            render()
        }
        nosButton.setOnClickListener { activateNos() }
        engineUpgradeButton.setOnClickListener { buyUpgrade(0) }
        ecuUpgradeButton.setOnClickListener { buyUpgrade(1) }
        turboUpgradeButton.setOnClickListener { buyUpgrade(2) }
        nosUpgradeButton.setOnClickListener { buyUpgrade(3) }
        bodykitUpgradeButton.setOnClickListener { buyUpgrade(4) }
        coolingUpgradeButton.setOnClickListener { buyUpgrade(5) }
        nextCarButton.setOnClickListener { buyOrSwitchCar() }
        switchCarButton.setOnClickListener { switchActiveCar() }
    }

    override fun onResume() {
        super.onResume()
        if (loop?.isActive != true) startGameLoop()
    }

    override fun onPause() {
        throttleHeld = false
        saveState()
        loop?.cancel()
        super.onPause()
    }

    private fun startGameLoop() {
        loop = lifecycleScope.launch {
            while (isActive) {
                delay(500L)
                tick()
            }
        }
    }

    private fun tick() {
        val now = System.currentTimeMillis()
         if (engineOn && !overheated) {
            // Passive income is intentionally retained: the running engine earns
            // a small baseline amount even when the player is not tapping.
            val passiveEarned = ((1L + turboLevels[activeCar] / 2L) * carIncomeMultiplier()).roundToInt().toLong().coerceAtLeast(1L)
            cash += passiveEarned
            totalEarnedCash += passiveEarned

            // RPM rises from individual throttle taps and smoothly falls back
            // toward idle when the player stops tapping.
            val idleRpm = 900 + engineLevels[activeCar] * 35
            if (now - lastRevAt > 180L) {
                rpm = if (rpm > idleRpm) max(idleRpm, rpm - 180) else idleRpm
            }

            // Low and medium RPM may warm the engine, but cannot overheat it.
            // Overheating is driven by sustained operation in the redline zone.
            val cooling = coolingLevels[activeCar]
            if (rpm >= 6_000) {
                val redlineLoad = ((rpm - 6_000) / 1_500.0).coerceIn(0.0, 1.0)
                val turboHeat = 1.0 + turboLevels[activeCar] * 0.06
                val coolingFactor = (1.0 - cooling * 0.055).coerceAtLeast(0.35)
                val heatPerHalfSecond = (0.35 + redlineLoad * 0.65) * turboHeat * coolingFactor
                temperature = (temperature + heatPerHalfSecond).coerceAtMost(125.0)
            } else if (rpm > idleRpm + 250) {
                temperature = (temperature + 0.035 - cooling * 0.025).coerceIn(28.0, 78.0)
            } else {
                temperature = (temperature + 0.01 - 0.10 - cooling * 0.04).coerceAtLeast(28.0)
            }

            if (temperature >= 112) {
                overheated = true
                engineOn = false
                throttleHeld = false
                rpm = 0
                statusMessage = 1
            }
        } else {
            temperature = max(28.0, temperature - (1.25 + coolingLevels[activeCar] * 0.18))
            rpm = 0
            if (overheated && temperature <= 72) {
                overheated = false
                statusMessage = 2
            }
        }

        if (launchChallengeActive && now >= launchChallengeEndsAt) {
            finishLaunchChallenge(launchChallengeTaps >= challengeTargetTaps())
        }

        if (now >= nextBriefcaseOfferAt && !briefcaseOfferDialogShowing &&
            raidState == 0 && !launchChallengeActive && !isFinishing) {
            showBriefcaseOffer()
        }

        if (raidState == 1) {
            val secondsLeft = ((raidDeadline - now + 999L) / 1_000L).coerceAtLeast(0L)
            val raidMessage = if (engineOn) R.string.ug_raid_warning else R.string.ug_raid_engine_off
            raidDialogText?.text = getString(raidMessage) + "\n" + secondsLeft
        }

        if (raidState == 1 && now >= raidDeadline) {
            if (engineOn) {
                val lostCash = cash / 2L
                val lostRep = if (rep > 0) max(1, (rep * 0.15).roundToInt()).coerceAtMost(rep) else 0
                cash = (cash - lostCash).coerceAtLeast(0L)
                rep = (rep - lostRep).coerceAtLeast(0)
                raidsFailed++
                statusMessage = 4
                raidDialogText?.text = getString(R.string.ug_raid_failed_detail, lostCash, lostRep)
            } else {
                rep += 30
                raidsSurvived++
                statusMessage = 3
                raidDialogText?.text = getString(R.string.ug_raid_success)
            }
            raidState = 2
            patrolEnd = now + 8_000L
        } else if (raidState == 2 && now >= patrolEnd) {
            raidState = 0
            statusMessage = 5
            raidDialog?.dismiss()
            raidDialog = null
            raidDialogText = null
            nextRaidAt = now + randomRaidDelay()
        } else if (briefcaseRaidPending && now >= briefcaseRaidAt) {
            when {
                now >= briefcaseRaidWindowEndsAt -> {
                    briefcaseRaidPending = false
                    briefcaseRaidAt = 0L
                }
                engineOn && raidState == 0 && !launchChallengeActive -> {
                    briefcaseRaidPending = false
                    briefcaseRaidTriggered = true
                    briefcaseRaidAt = 0L
                    briefcaseRaidWindowEndsAt = 0L
                    raidState = 1
                    raidDeadline = now + 3_000L
                    statusMessage = 6
                    showRaidDialog()
                }
                else -> briefcaseRaidAt = now + 30_000L
            }
        } else if (raidState == 0 && now >= nextRaidAt) {
            if (launchChallengeActive) {
                nextRaidAt = now + 10_000L
            } else if (engineOn) {
                raidState = 1
                raidDeadline = now + 3_000L
                statusMessage = 6
                showRaidDialog()
            } else {
                nextRaidAt = now + 12_000L
            }
        }

        saveState()
        render()
    }

    private fun earnFromClick() {
        // Clicking the throttle earns money only while the engine is running.
        if (!engineOn || overheated || raidState != 0) return

        val now = System.currentTimeMillis()
        val nosActive = now < nosUntil
        val idleRpm = 900 + engineLevels[activeCar] * 35
        val rpmGain = 260 + engineLevels[activeCar] * 12 +
            ecuLevels[activeCar] * 8 + turboLevels[activeCar] * 12 +
            if (nosActive) 45 else 0
        rpm = minOf(7_500, max(idleRpm, rpm) + rpmGain)
        lastRevAt = now

        val multiplier = 1.0 + ecuLevels[activeCar] * 0.18 +
            turboLevels[activeCar] * 0.35 + if (nosActive) 1.0 else 0.0
        val earned = max(1, (rpm / 1_000.0 * multiplier * carIncomeMultiplier()).roundToInt()).toLong()
        lastClickEarned = earned
        lastThrottleTapAt = now
        totalThrottleTaps++
        totalEarnedCash += earned
        if (launchChallengeActive) launchChallengeTaps++
        throttleButton.animate().scaleX(0.97f).scaleY(0.97f).setDuration(45L).withEndAction {
            throttleButton.animate().scaleX(1f).scaleY(1f).setDuration(85L).start()
        }.start()
        cash += earned
        repProgress += earned
        while (repProgress >= 150L) {
            rep++
            repProgress -= 150L
        }

        // Every tap adds heat, including on the completely stock starter car.
        // A throttle tap adds an RPM-dependent burst of heat; better cooling dampens it.
        val rpmRatio = (rpm / 7_500.0).coerceIn(0.0, 1.0)
        val tapHeat = if (rpm >= 6_000) 0.20 + rpmRatio * 0.35 else 0.025 + rpmRatio * 0.04
        val tapCoolingFactor = (1.0 - coolingLevels[activeCar] * 0.055).coerceAtLeast(0.35)
        temperature = (temperature + tapHeat * tapCoolingFactor).coerceAtMost(125.0)
        if (temperature >= 112) {
            overheated = true
            engineOn = false
            throttleHeld = false
            rpm = 0
            toast(R.string.ug_overheat)
        }
        if (launchChallengeActive && launchChallengeTaps >= challengeTargetTaps()) {
            finishLaunchChallenge(true)
        } else {
            saveState()
            render()
        }
    }

    private fun showRaidDialog() {
        if (raidDialog?.isShowing == true) return
        val dialog = Dialog(this)
        val density = resources.displayMetrics.density
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((24 * density).toInt(), (28 * density).toInt(),
                (24 * density).toInt(), (28 * density).toInt())
            setBackgroundColor(Color.rgb(10, 14, 22))
        }
        val eventCar = ImageView(this).apply {
            setImageDrawable(carImage.drawable)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            contentDescription = getString(R.string.ug_car_art)
        }
        val headline = TextView(this).apply {
            text = getString(R.string.ug_police_popup_title)
            setTextColor(Color.rgb(255, 65, 75))
            textSize = 30f
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val message = TextView(this).apply {
            text = getString(R.string.ug_raid_warning)
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, (20 * density).toInt(), 0, (20 * density).toInt())
        }
        val kill = Button(this).apply {
            text = getString(R.string.ug_kill_engine)
            setOnClickListener {
                if (raidState != 1 || !engineOn) return@setOnClickListener
                engineOn = false
                throttleHeld = false
                lastRevAt = 0L
                rpm = 0
                render()
                eventCar.setImageDrawable(carImage.drawable)
                isEnabled = false
                raidDialogText?.text = getString(R.string.ug_raid_engine_off)
            }
        }
        panel.addView(eventCar, LinearLayout.LayoutParams(-1, (170 * density).toInt()))
        panel.addView(headline, LinearLayout.LayoutParams(-1, -2))
        panel.addView(message, LinearLayout.LayoutParams(-1, -2))
        panel.addView(kill, LinearLayout.LayoutParams(-1, -2))
        dialog.setContentView(panel)
        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.rgb(10, 14, 22)))
        raidDialog = dialog
        raidDialogText = message
    }

    /**
     * Switches between real screens. The selected page is the only visible page;
     * shared cash/REP header and navigation stay fixed above it.
     */
    private fun showTab(index: Int) {
        garagePanel.visibility = if (index == 0) View.VISIBLE else View.GONE
        tuningPanel.visibility = if (index == 1) View.VISIBLE else View.GONE
        eventPanel.visibility = if (index == 2) View.VISIBLE else View.GONE
        statsPanel.visibility = if (index == 3) View.VISIBLE else View.GONE

        val tabs = listOf(navGarage, navTuning, navEvent, navStats)
        tabs.forEachIndexed { tabIndex, button ->
            val selected = tabIndex == index
            button.setBackgroundResource(
                if (selected) R.drawable.clicker_button_primary else R.drawable.clicker_button_dark
            )
            button.setTextColor(if (selected) Color.WHITE else Color.rgb(170, 182, 194))
        }
    }

    private fun startLaunchChallenge() {
        val now = System.currentTimeMillis()
        if (!engineOn || overheated || raidState != 0) {
            toast(R.string.ug_event_challenge_need_engine)
            return
        }
        if (now < launchChallengeCooldownUntil) return
        launchChallengeActive = true
        launchChallengeEndsAt = now + challengeDurationSeconds() * 1_000L
        launchChallengeTaps = 0
        launchChallengeResultText = ""
        launchChallengeResultUntil = 0L
        showTab(0)
        render()
    }

    private fun finishLaunchChallenge(won: Boolean) {
        if (!launchChallengeActive) return
        launchChallengeActive = false
        launchChallengeCooldownUntil = System.currentTimeMillis() + 90_000L
        if (won) {
            val cashReward = challengeCashReward()
            val repReward = challengeRepReward()
            cash += cashReward
            totalEarnedCash += cashReward
            rep += repReward
            challengeWins++
            launchChallengeResultText = getString(R.string.ug_event_challenge_won, cashReward, repReward)
            launchChallengeLevel = (launchChallengeLevel + 1).coerceAtMost(100_000)
        } else {
            challengeLosses++
            launchChallengeResultText = getString(R.string.ug_event_challenge_lost, challengeTargetTaps())
        }
        launchChallengeResultUntil = System.currentTimeMillis() + 8_000L
        saveState()
        render()
        showChallengeResultDialog(won)
    }

    private fun showChallengeResultDialog(won: Boolean) {
        val density = resources.displayMetrics.density
        val dialog = Dialog(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((24 * density).toInt(), (28 * density).toInt(),
                (24 * density).toInt(), (28 * density).toInt())
            setBackgroundColor(Color.rgb(10, 14, 22))
        }
        val title = TextView(this).apply {
            text = getString(if (won) R.string.ug_event_success_title else R.string.ug_event_failed_title)
            setTextColor(if (won) Color.rgb(37, 185, 210) else Color.rgb(255, 75, 82))
            textSize = 26f
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val details = TextView(this).apply {
            text = launchChallengeResultText
            setTextColor(Color.WHITE)
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, (22 * density).toInt(), 0, (22 * density).toInt())
        }
        val close = Button(this).apply {
            text = getString(R.string.ug_result_close)
            setOnClickListener { dialog.dismiss() }
        }
        panel.addView(title, LinearLayout.LayoutParams(-1, -2))
        panel.addView(details, LinearLayout.LayoutParams(-1, -2))
        panel.addView(close, LinearLayout.LayoutParams(-1, -2))
        dialog.setContentView(panel)
        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.rgb(10, 14, 22)))
    }

    private fun activateNos() {
        val now = System.currentTimeMillis()
        if (nosLevels[activeCar] == 0) {
            toast(R.string.ug_no_nos_owned)
        } else if (!engineOn || overheated || raidState != 0 || now < nosCooldownUntil) {
            toast(R.string.ug_nos_unavailable)
        } else {
            nosUntil = now + 5_000L
            nosCooldownUntil = now + 25_000L
            toast(R.string.ug_nos_active)
        }
        render()
    }

    private fun buyUpgrade(type: Int) {
        if (raidState != 0) {
            toast(R.string.ug_wait_patrol)
            return
        }
        val level = when (type) {
            0 -> engineLevels[activeCar]
            1 -> ecuLevels[activeCar]
            2 -> turboLevels[activeCar]
            3 -> nosLevels[activeCar]
            4 -> bodyStages[activeCar]
            else -> coolingLevels[activeCar]
        }
        val maxLevel = if (type == 4) 2 else if (type == 3) 1 else 10
        if (level >= maxLevel) {
            toast(R.string.ug_upgrade_max)
            return
        }
        val cost = upgradeCost(type, level)
        if (cash < cost) {
            toast(R.string.not_enough_money)
            return
        }
        cash -= cost
        when (type) {
            0 -> engineLevels[activeCar]++
            1 -> ecuLevels[activeCar]++
            2 -> turboLevels[activeCar]++
            3 -> nosLevels[activeCar]++
            4 -> {
                bodyStages[activeCar]++
                rep += if (bodyStages[activeCar] == 1) 35 else 90
            }
            5 -> coolingLevels[activeCar]++
        }
        saveState()
        render()
    }

    private fun upgradeCost(type: Int, level: Int): Long {
        val base = when (type) {
            0 -> 180L
            1 -> 260L
            2 -> 550L
            3 -> 1_200L
            4 -> if (level == 0) 1_500L else 5_000L
            5 -> 700L
            else -> 700L
        }
        return when (type) {
            4 -> base
            5 -> (base * Math.pow(1.55, level.toDouble())).toLong()
            else -> (base * Math.pow(1.72, level.toDouble())).toLong()
        }
    }

    private fun buyOrSwitchCar() {
        if (raidState != 0) {
            toast(R.string.ug_wait_patrol)
            return
        }
        val next = (0 until cars.size).firstOrNull { !owned[it] } ?: return
        val car = cars[next]
        if (rep < car.repCost) {
            toast(R.string.ug_no_rep)
            return
        }
        if (cash < car.cashCost) {
            toast(R.string.ug_no_cash)
            return
        }
        cash -= car.cashCost
        owned[next] = true
        // Unlocking a car must not silently change the active vehicle.
        // Switching remains a separate, explicit player action.
        saveState()
        render()
        toast(R.string.ug_car_purchased)
    }

    private fun switchActiveCar() {
        if (raidState != 0) {
            toast(R.string.ug_wait_patrol)
            return
        }

        // Always let the player choose an exact vehicle. Never cycle/randomize
        // the active car when the garage switch control is pressed.
        val choices = cars.mapIndexed { index, car ->
            val name = getString(car.nameRes)
            if (owned[index]) {
                getString(R.string.ug_car_choice_owned, name,
                    if (index == activeCar) getString(R.string.ug_car_choice_current) else getString(R.string.ug_car_choice_select))
            } else {
                getString(R.string.ug_car_choice_locked, name, car.cashCost, car.repCost)
            }
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(R.string.ug_choose_car)
            .setItems(choices) { _, selectedIndex ->
                if (!owned[selectedIndex]) {
                    Toast.makeText(this, R.string.ug_car_locked, Toast.LENGTH_SHORT).show()
                    return@setItems
                }
                if (selectedIndex == activeCar) return@setItems
                activeCar = selectedIndex
                resetEngineForCarChange()
            }
            .setNegativeButton(R.string.ug_result_close, null)
            .show()
    }

    private fun resetEngineForCarChange() {
        engineOn = true
        overheated = false
        throttleHeld = false
        lastRevAt = 0L
        temperature = 42.0
        rpm = 900
        saveState()
        render()
    }

    // Patrol frequency scales with reputation, with natural variation rather than fixed intervals.
    private fun randomRaidDelay(): Long {
        val base = when {
            rep >= 5_000 -> 180_000L
            rep >= 1_000 -> 300_000L
            else -> 600_000L
        }
        val spread = 60_000L
        return Random.nextLong((base - spread).coerceAtLeast(60_000L), base + spread + 1L)
    }

    private fun carIncomeMultiplier(): Double = when (activeCar) {
        0 -> 1.0
        1 -> 1.8
        2 -> 3.2
        3 -> 5.0
        else -> 8.0
    }

    private fun challengeTargetTaps(): Int = 18 + (launchChallengeLevel - 1) * 2
    private fun challengeDurationSeconds(): Int = 15 + (launchChallengeLevel - 1) / 3
    private fun challengeCashReward(): Long = (750.0 * (1.0 + (launchChallengeLevel - 1) * 0.12) * carIncomeMultiplier()).toLong()
    private fun challengeRepReward(): Int = 45 + (launchChallengeLevel - 1) * 6

    private fun showBriefcaseOffer() {
        if (briefcaseOfferDialogShowing || System.currentTimeMillis() < briefcaseCooldownUntil) return
        briefcaseOfferDialogShowing = true
        AlertDialog.Builder(this)
            .setTitle(R.string.ug_briefcase_title)
            .setMessage(R.string.ug_briefcase_offer)
            .setNegativeButton(R.string.ug_briefcase_leave) { _, _ ->
                briefcaseOfferDialogShowing = false
                nextBriefcaseOfferAt = System.currentTimeMillis() + Random.nextLong(240_000L, 480_001L)
                saveState()
            }
            .setPositiveButton(R.string.ug_briefcase_take) { _, _ ->
                briefcaseOfferDialogShowing = false
                takeBriefcase()
            }
            .setOnCancelListener {
                briefcaseOfferDialogShowing = false
                nextBriefcaseOfferAt = System.currentTimeMillis() + Random.nextLong(240_000L, 480_001L)
                saveState()
            }
            .show()
    }

    private fun takeBriefcase() {
        val now = System.currentTimeMillis()
        if (raidState != 0 || launchChallengeActive) return
        val reward = Random.nextLong(2_500L, 4_001L)
        cash += reward
        totalEarnedCash += reward
        briefcaseCount++
        briefcaseCooldownUntil = now + 15L * 60L * 1_000L
        briefcaseLastRisk = Random.nextInt(100) < 85
        briefcaseRaidTriggered = false
        briefcaseRaidPending = briefcaseLastRisk
        briefcaseRaidAt = if (briefcaseLastRisk) now + Random.nextLong(1_000L, 60_001L) else 0L
        briefcaseRaidWindowEndsAt = if (briefcaseLastRisk) now + 60_000L else 0L
        nextBriefcaseOfferAt = briefcaseCooldownUntil + Random.nextLong(240_000L, 480_001L)
        nextRaidAt = maxOf(nextRaidAt, briefcaseCooldownUntil + randomRaidDelay())
        AlertDialog.Builder(this)
            .setTitle(R.string.ug_briefcase_title)
            .setMessage(getString(R.string.ug_briefcase_taken, reward))
            .setPositiveButton(R.string.ug_result_close, null)
            .show()
        saveState()
        render()
    }

    private fun render() {
        val car = cars[activeCar]
        cashText.text = getString(R.string.ug_cash, cash)
        repText.text = getString(R.string.ug_rep, rep)
        rankText.text = when {
            rep >= 500 -> getString(R.string.ug_rank_elite)
            rep >= 200 -> getString(R.string.ug_rank_recognized)
            rep >= 50 -> getString(R.string.ug_rank_local)
            else -> getString(R.string.ug_rank_nobody)
        }
        carNameText.text = getString(car.nameRes)
        val stageNumber = bodyStages[activeCar] + 1
        stageText.text = getString(R.string.ug_stage, stageNumber, getString(R.string.ug_bodykit))
        // Use only the exact stage + engine-state artwork. Legacy car art is
        // deliberately never used as a fallback for a missing UG asset.
        val lightSuffix = if (engineOn) "on" else "off"
        val exactArtName = "ug_car_${(activeCar + 1).toString().padStart(2, '0')}_stage_${stageNumber}_lights_${lightSuffix}"
        val exactArtId = resources.getIdentifier(exactArtName, "drawable", packageName)
        if (exactArtId != 0) {
            carImage.setImageResource(exactArtId)
            carImage.visibility = View.VISIBLE
            artMissingText.visibility = View.GONE
        } else {
            carImage.setImageDrawable(null)
            carImage.visibility = View.GONE
            artMissingText.text = getString(R.string.ug_missing_art, exactArtName)
            artMissingText.visibility = View.VISIBLE
        }

        val power = car.basePower + (engineLevels[activeCar] - 1) * 12 +
            (ecuLevels[activeCar] - 1) * 8 + turboLevels[activeCar] * 22
        powerText.text = getString(R.string.ug_power, power, engineLevels[activeCar],
            ecuLevels[activeCar], turboLevels[activeCar])
        rpmText.text = getString(R.string.ug_rpm, rpm)
        rpmProgress.progress = (rpm * 100 / 8_000).coerceIn(0, 100)
        rpmProgress.progressTintList = android.content.res.ColorStateList.valueOf(
            if (rpm >= 6_000) Color.rgb(255, 75, 82) else Color.rgb(0, 190, 220))
        tempText.setTextColor(when {
            temperature >= 95 -> Color.rgb(255, 75, 82)
            temperature >= 75 -> Color.rgb(255, 180, 65)
            else -> Color.rgb(155, 180, 205)
        })
        tempText.text = getString(R.string.ug_temperature, temperature.roundToInt())
        throttleButton.isEnabled = engineOn && !overheated && raidState == 0
        throttleButton.alpha = if (throttleButton.isEnabled) 1f else 0.45f
        throttleButton.text = if (System.currentTimeMillis() - lastThrottleTapAt < 650L)
            getString(R.string.ug_throttle_gain, lastClickEarned)
        else getString(R.string.ug_hold_gas)
        engineButton.text = getString(if (engineOn || raidState != 0) R.string.ug_kill_engine else R.string.ug_start_engine)
        engineButton.isEnabled = when (raidState) {
            1 -> engineOn
            2 -> false
            else -> !overheated || engineOn
        }
        nosButton.isEnabled = true
        val nosNow = System.currentTimeMillis()
        val nosActive = nosNow < nosUntil
        nosButton.text = if (nosActive) getString(R.string.ug_nos_active) else getString(R.string.ug_nos)
        val rechargeDuration = (nosCooldownUntil - nosUntil).coerceAtLeast(1L)
        nosChargeProgress.progress = when {
            nosLevels[activeCar] == 0 -> 0
            nosActive -> 0
            nosCooldownUntil == 0L || nosNow >= nosCooldownUntil -> 100
            else -> (((nosNow - nosUntil).coerceAtLeast(0L) * 100L) / rechargeDuration).toInt().coerceIn(0, 100)
        }
        nosChargeProgress.progressTintList = android.content.res.ColorStateList.valueOf(
            if (nosChargeProgress.progress >= 100) Color.rgb(35, 190, 215) else Color.rgb(242, 138, 50)
        )

        engineUpgradeButton.text = if (engineLevels[activeCar] >= 10)
            getString(R.string.ug_engine_max) else getString(R.string.ug_engine_level,
                engineLevels[activeCar], upgradeCost(0, engineLevels[activeCar]))
        ecuUpgradeButton.text = if (ecuLevels[activeCar] >= 10)
            getString(R.string.ug_ecu_max) else getString(R.string.ug_ecu_level,
                ecuLevels[activeCar], upgradeCost(1, ecuLevels[activeCar]))
        turboUpgradeButton.text = when {
            turboLevels[activeCar] >= 10 -> getString(R.string.ug_turbo_max)
            turboLevels[activeCar] == 0 -> getString(R.string.ug_turbo_stock, upgradeCost(2, 0))
            else -> getString(R.string.ug_turbo_level, turboLevels[activeCar],
                upgradeCost(2, turboLevels[activeCar]))
        }
        nosUpgradeButton.text = if (nosLevels[activeCar] > 0) getString(R.string.ug_nos_owned) else
            getString(R.string.ug_nos_upgrade_level, nosLevels[activeCar], upgradeCost(3, nosLevels[activeCar]))
        bodykitUpgradeButton.text = if (bodyStages[activeCar] >= 2) getString(R.string.ug_body_max) else
            getString(R.string.ug_body_level, bodyStages[activeCar] + 1, upgradeCost(4, bodyStages[activeCar]))
        coolingUpgradeButton.text = when {
            coolingLevels[activeCar] >= 10 -> getString(R.string.ug_cooling_max)
            coolingLevels[activeCar] == 0 -> getString(R.string.ug_cooling_stock,
                upgradeCost(5, coolingLevels[activeCar]))
            else -> getString(R.string.ug_cooling_level, coolingLevels[activeCar],
                upgradeCost(5, coolingLevels[activeCar]))
        }

        val next = (0 until cars.size).firstOrNull { !owned[it] }
        if (next == null) {
            nextCarButton.visibility = View.GONE
        } else {
            val nextCar = cars[next]
            nextCarButton.visibility = View.VISIBLE
            nextCarButton.text = getString(R.string.ug_buy_car, getString(nextCar.nameRes),
                nextCar.cashCost, nextCar.repCost)
        }
        switchCarButton.visibility = if (owned.count { it } > 1) View.VISIBLE else View.GONE
        switchCarButton.text = getString(R.string.ug_switch_car)
        val now = System.currentTimeMillis()
        val challengeSeconds = ((launchChallengeEndsAt - now + 999L) / 1_000L).coerceAtLeast(0L).toInt()
        val targetTaps = challengeTargetTaps()
        eventChallengeButton.isEnabled = when {
            launchChallengeActive -> false
            now < launchChallengeCooldownUntil -> false
            else -> engineOn && !overheated && raidState == 0
        }
        briefcaseButton.visibility = View.GONE
        briefcaseStatusText.visibility = View.GONE
        briefcaseButton.isEnabled = false
        briefcaseButton.alpha = if (briefcaseButton.isEnabled) 1f else 0.55f
        briefcaseButton.text = if (now < briefcaseCooldownUntil) {
            getString(R.string.ug_briefcase_cooldown_button,
                ((briefcaseCooldownUntil - now + 59_999L) / 60_000L).toInt())
        } else getString(R.string.ug_briefcase_take_button)
        briefcaseStatusText.text = ""
        eventChallengeButton.alpha = if (eventChallengeButton.isEnabled || launchChallengeActive) 1f else 0.55f
        eventChallengeButton.text = when {
            launchChallengeActive -> getString(R.string.ug_event_challenge_active, challengeSeconds, launchChallengeTaps, targetTaps)
            now < launchChallengeCooldownUntil -> getString(
                R.string.ug_event_challenge_cooldown,
                ((launchChallengeCooldownUntil - now + 999L) / 1_000L).toInt()
            )
            else -> getString(R.string.ug_event_challenge_start)
        }
        eventProgressBar.max = targetTaps
        eventProgressBar.progress = launchChallengeTaps.coerceIn(0, targetTaps)

        eventText.text = when {
            launchChallengeActive -> getString(
                R.string.ug_event_live_status,
                challengeSeconds,
                launchChallengeTaps,
                (targetTaps - launchChallengeTaps).coerceAtLeast(0),
                targetTaps
            )
            raidState == 1 -> getString(R.string.ug_raid_warning)
            launchChallengeResultText.isNotEmpty() && now < launchChallengeResultUntil -> launchChallengeResultText

            raidState == 2 -> getString(R.string.ug_wait_patrol)
            statusMessage == 1 -> getString(R.string.ug_overheat)
            statusMessage == 2 -> getString(R.string.ug_cooled)
            statusMessage == 3 -> getString(R.string.ug_raid_success)
            statusMessage == 4 -> getString(R.string.ug_raid_failed)
            statusMessage == 5 -> getString(R.string.ug_patrol_gone)
            else -> getString(R.string.ug_ready)
        }
        statsText.text = getString(
            R.string.ug_stats_summary,
            cash, rep, totalEarnedCash, totalThrottleTaps, launchChallengeLevel,
            challengeWins, challengeLosses, briefcaseCount, raidsSurvived, raidsFailed
        )
    }

    private fun loadState() {
        val p = getSharedPreferences("clicker_v2", MODE_PRIVATE)
        if (!p.getBoolean("legacy_migration_complete", false)) {
            if (!p.contains("cash")) migrateLegacyClickerState(p)
            p.edit().putBoolean("legacy_migration_complete", true).apply()
        }
        cash = p.getLong("cash", 250L)
        rep = p.getInt("rep", 0)
        repProgress = p.getLong("rep_progress", 0L).coerceIn(0L, 149L)
        activeCar = p.getInt("active_car", 0).coerceIn(0, 4)
        for (i in 0..4) {
            owned[i] = p.getBoolean("owned_" + i, i == 0)
            engineLevels[i] = p.getInt("engine_" + i, 1).coerceIn(1, 10)
            ecuLevels[i] = p.getInt("ecu_" + i, 1).coerceIn(1, 10)
            turboLevels[i] = p.getInt("turbo_" + i, 0).coerceIn(0, 10)
            nosLevels[i] = p.getInt("nos_" + i, 0).coerceIn(0, 1)
            bodyStages[i] = p.getInt("body_" + i, 0).coerceIn(0, 2)
            coolingLevels[i] = p.getInt("cooling_" + i, 0).coerceIn(0, 10)
        }
        if (!owned[activeCar]) activeCar = 0
        launchChallengeLevel = p.getInt("challenge_level", 1).coerceIn(1, 100_000)
        challengeWins = p.getInt("challenge_wins", 0).coerceAtLeast(0)
        challengeLosses = p.getInt("challenge_losses", 0).coerceAtLeast(0)
        totalThrottleTaps = p.getLong("total_throttle_taps", 0L).coerceAtLeast(0L)
        totalEarnedCash = p.getLong("total_earned_cash", 0L).coerceAtLeast(0L)
        raidsSurvived = p.getInt("raids_survived", 0).coerceAtLeast(0)
        raidsFailed = p.getInt("raids_failed", 0).coerceAtLeast(0)
        briefcaseCount = p.getInt("briefcase_count", 0).coerceAtLeast(0)
        briefcaseRaidPending = p.getBoolean("briefcase_raid_pending", false)
        briefcaseLastRisk = p.getBoolean("briefcase_last_risk", false)
        briefcaseRaidTriggered = p.getBoolean("briefcase_raid_triggered", false)
        briefcaseRaidAt = p.getLong("briefcase_raid_at", 0L)
        briefcaseRaidWindowEndsAt = p.getLong("briefcase_raid_window_ends_at", 0L)
        briefcaseCooldownUntil = p.getLong("briefcase_cooldown_until", 0L)
        nextBriefcaseOfferAt = p.getLong("next_briefcase_offer_at", 0L)
    }

    /** One-time import from the original clicker_final save; the old save is never modified. */
    private fun migrateLegacyClickerState(target: android.content.SharedPreferences) {
        val legacy = getSharedPreferences("clicker_final", MODE_PRIVATE)
        if (!legacy.contains("money") && !legacy.contains("carLevel")) return
        val oldCarLevel = legacy.getInt("carLevel", 0).coerceIn(0, 3)
        val edit = target.edit()
        edit.putLong("cash", legacy.getInt("money", 250).toLong().coerceAtLeast(0L))
        edit.putInt("active_car", oldCarLevel)
        for (i in 0..4) {
            edit.putBoolean("owned_$i", i <= oldCarLevel)
            edit.putInt("engine_$i", legacy.getInt("engine_lvl_$i", 1).coerceIn(1, 10))
            edit.putInt("ecu_$i", legacy.getInt("suspension_lvl_$i", 1).coerceIn(1, 10))
            edit.putInt("turbo_$i", if (legacy.getBoolean("turbo_$i", false)) 1 else 0)
            edit.putInt("nos_$i", if (legacy.getBoolean("nitro_$i", false)) 1 else 0)
            edit.putInt("body_$i", 0)
            edit.putInt("cooling_$i", 0)
        }
        edit.apply()
    }

    private fun saveState() {
        getSharedPreferences("clicker_v2", MODE_PRIVATE).edit().apply {
            putLong("cash", cash)
            putInt("rep", rep)
            putLong("rep_progress", repProgress)
            putInt("active_car", activeCar)
            putInt("challenge_level", launchChallengeLevel)
            putInt("challenge_wins", challengeWins)
            putInt("challenge_losses", challengeLosses)
            putLong("total_throttle_taps", totalThrottleTaps)
            putLong("total_earned_cash", totalEarnedCash)
            putInt("raids_survived", raidsSurvived)
            putInt("raids_failed", raidsFailed)
            putInt("briefcase_count", briefcaseCount)
            putBoolean("briefcase_raid_pending", briefcaseRaidPending)
            putBoolean("briefcase_last_risk", briefcaseLastRisk)
            putBoolean("briefcase_raid_triggered", briefcaseRaidTriggered)
            putLong("briefcase_raid_at", briefcaseRaidAt)
            putLong("briefcase_raid_window_ends_at", briefcaseRaidWindowEndsAt)
            putLong("briefcase_cooldown_until", briefcaseCooldownUntil)
            putLong("next_briefcase_offer_at", nextBriefcaseOfferAt)
            putLong("next_raid_at", nextRaidAt)
            for (i in 0..4) {
                putBoolean("owned_" + i, owned[i])
                putInt("engine_" + i, engineLevels[i])
                putInt("ecu_" + i, ecuLevels[i])
                putInt("turbo_" + i, turboLevels[i])
                putInt("nos_" + i, nosLevels[i])
                putInt("body_" + i, bodyStages[i])
                putInt("cooling_" + i, coolingLevels[i])
            }
            apply()
        }
    }

    private fun toast(messageRes: Int) {
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
    }
}