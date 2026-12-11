package com.example.drivemate

import android.os.Bundle
import android.view.View
import android.view.Gravity
import android.app.Dialog
import androidx.appcompat.app.AlertDialog
import android.view.WindowManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.widget.LinearLayout
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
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
        CarSpec(R.string.clicker_car_street, "street_compact", 145, 4_500L, 120),
        CarSpec(R.string.clicker_car_wangan, "wangan_spec", 280, 22_000L, 500),
        CarSpec(R.string.clicker_car_lancer, "lancer_evo", 360, 75_000L, 1_000)
    )

    private var cash = 250L
    private var rep = 0
    private var activeCar = 0
    private val owned = booleanArrayOf(true, false, false, false)
    private val engineLevels = IntArray(4) { 1 }
    private val ecuLevels = IntArray(4) { 1 }
    private val turboLevels = IntArray(4) { 0 }
    private val nosLevels = IntArray(4) { 0 }
    private val bodyStages = IntArray(4) { 0 }
    private val coolingLevels = IntArray(4) { 0 }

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
    private var launchChallengeResultRes = 0
    private var launchChallengeResultUntil = 0L
    private var launchChallengeLevel = 1
    private var briefcaseRiskUntil = 0L
    private var briefcaseRaidAt = 0L
    private var briefcaseCooldownUntil = 0L
    private var raidFromBriefcase = false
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
    private lateinit var briefcaseEventButton: Button
    private lateinit var rpmRedZone: View
    private lateinit var rpmRedlineMarker: View
    private lateinit var clickerScroll: ScrollView
    private lateinit var tuningHeader: TextView
    private lateinit var navRide: Button
    private lateinit var navTuning: Button
    private lateinit var navEvent: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_clicker)
        bindViews()
        loadState()
        nextRaidAt = System.currentTimeMillis() + randomRaidDelay()
        setupActions()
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
        briefcaseEventButton = findViewById(R.id.briefcaseEventButton)
        rpmRedZone = findViewById(R.id.rpmRedZone)
        rpmRedlineMarker = findViewById(R.id.rpmRedlineMarker)
        findViewById<View>(R.id.rpmGaugeContainer).post {
            val gauge = findViewById<View>(R.id.rpmGaugeContainer)
            val redWidth = gauge.width / 4
            rpmRedZone.layoutParams = rpmRedZone.layoutParams.apply { width = redWidth }
            rpmRedlineMarker.translationX = -redWidth.toFloat()
        }
        clickerScroll = findViewById(R.id.clickerScroll)
        tuningHeader = findViewById(R.id.tuningHeader)
        navRide = findViewById(R.id.navRide)
        navTuning = findViewById(R.id.navTuning)
        navEvent = findViewById(R.id.navEvent)
    }

    private fun setupActions() {
        throttleButton.setOnClickListener { earnFromClick() }
        eventChallengeButton.setOnClickListener { startLaunchChallenge() }
        briefcaseEventButton.setOnClickListener { showBriefcaseOffer() }
        navRide.setOnClickListener {
            selectMenuTab(navRide)
            clickerScroll.smoothScrollTo(0, 0)
        }
        navTuning.setOnClickListener {
            selectMenuTab(navTuning)
            clickerScroll.smoothScrollTo(0, tuningHeader.top)
        }
        navEvent.setOnClickListener {
            selectMenuTab(navEvent)
            clickerScroll.smoothScrollTo(0, eventChallengeButton.top)
        }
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
            val carIncomeFactor = carIncomeMultiplier()
            cash += max(1L, ((1L + turboLevels[activeCar] / 2L) * carIncomeFactor).roundToInt().toLong())

            // RPM rises from individual throttle taps and smoothly falls back
            // toward idle when the player stops tapping.
            val idleRpm = 900 + engineLevels[activeCar] * 35
            if (now - lastRevAt > 180L) {
                rpm = if (rpm > idleRpm) max(idleRpm, rpm - 300) else idleRpm
            }

            // Normal driving warms the engine gently, but cannot overheat it.
            // Significant heat is generated only while the needle is in the red zone.
            val cooling = coolingLevels[activeCar]
            val turboHeat = 1.0 + turboLevels[activeCar] * 0.08 + if (now < nosUntil) 0.18 else 0.0
            val coolingFactor = (1.0 - cooling * 0.10).coerceAtLeast(0.25)
            if (rpm >= 6_000) {
                val redlineLoad = ((rpm - 6_000) / 1_500.0).coerceIn(0.0, 1.0)
                // Redline still creates heat, but sustained tapping remains playable.
                // Cooling upgrades and low-load intervals meaningfully reduce the buildup.
                val redlineHeat = (0.08 + redlineLoad * 0.22) * turboHeat * coolingFactor
                temperature = (temperature + redlineHeat).coerceAtMost(125.0)
            } else {
                val normalWarmup = if (rpm > idleRpm + 250) 0.035 else 0.02
                val passiveCooling = 0.05 + cooling * 0.04
                temperature = (temperature + normalWarmup - passiveCooling)
                    .coerceIn(28.0, 68.0)
            }

            if (rpm >= 6_000 && temperature >= 118) {
                overheated = true
                engineOn = false
                throttleHeld = false
                rpm = 0
                statusMessage = 1
            }
        } else {
            // When the player lifts off or the engine shuts down, recover quickly.
            temperature = max(28.0, temperature - (3.5 + coolingLevels[activeCar] * 0.55))
            rpm = 0
            if (overheated && temperature <= 65) {
                overheated = false
                statusMessage = 2
            }
        }

        if (launchChallengeActive && now >= launchChallengeEndsAt) {
            launchChallengeActive = false
            launchChallengeCooldownUntil = now + 90_000L
            if (launchChallengeTaps >= challengeTargetTaps()) {
                cash += challengeCashReward()
                rep += challengeRepReward()
                launchChallengeLevel++
                statusMessage = 7
                launchChallengeResultRes = R.string.ug_event_challenge_won
            } else {
                launchChallengeResultRes = R.string.ug_event_challenge_lost
            }
            launchChallengeResultUntil = now + 5_000L
        }

        if (briefcaseRiskUntil > 0L && now >= briefcaseRiskUntil) {
            briefcaseRiskUntil = 0L
            briefcaseRaidAt = 0L
        }
        if (raidState == 0 && briefcaseRaidAt > 0L && now >= briefcaseRaidAt) {
            raidFromBriefcase = true
            briefcaseRaidAt = 0L
            briefcaseRiskUntil = 0L
            raidState = 1
            raidDeadline = now + 6_000L
            statusMessage = 6
            showRaidDialog()
        }

        if (raidState == 1) {
            val secondsLeft = ((raidDeadline - now + 999L) / 1_000L).coerceAtLeast(0L)
            val raidMessage = if (engineOn) R.string.ug_raid_warning else R.string.ug_raid_engine_off
            raidDialogText?.text = getString(raidMessage) + "\n" + secondsLeft
        }

        if (raidState == 1 && now >= raidDeadline) {
            if (engineOn) {
                cash = max(0L, cash - if (raidFromBriefcase) 1_500L else 100L)
                statusMessage = 4
            } else {
                rep += if (raidFromBriefcase) 100 else 30
                statusMessage = 3
            }
            raidFromBriefcase = false
            raidState = 2
            patrolEnd = now + 8_000L
            raidDialogText?.text = getString(if (engineOn) R.string.ug_raid_failed else R.string.ug_raid_success)
        } else if (raidState == 2 && now >= patrolEnd) {
            raidState = 0
            statusMessage = 5
            raidDialog?.dismiss()
            raidDialog = null
            raidDialogText = null
            nextRaidAt = now + randomRaidDelay()
        } else if (raidState == 0 && briefcaseRaidAt == 0L && briefcaseRiskUntil == 0L && now >= nextRaidAt) {
            if (launchChallengeActive) {
                nextRaidAt = now + 10_000L
            } else if (engineOn) {
                raidState = 1
                raidDeadline = now + 6_000L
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
        // A single tap should nudge the revs, not throw the needle across the gauge.
        val rpmGain = 120 + engineLevels[activeCar] * 5 +
            ecuLevels[activeCar] * 3 + turboLevels[activeCar] * 5 +
            if (nosActive) 40 else 0
        rpm = minOf(7_500, max(idleRpm, rpm) + rpmGain)
        lastRevAt = now

        val multiplier = carIncomeMultiplier() * (1.0 + ecuLevels[activeCar] * 0.18 +
            turboLevels[activeCar] * 0.35 + bodyStages[activeCar] * 0.12 +
            if (nosActive) 1.0 else 0.0)
        val earned = max(1, (rpm / 1_000.0 * multiplier).toInt()).toLong()
        lastClickEarned = earned
        lastThrottleTapAt = now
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

        // Taps do not add artificial heat. The game loop heats the engine
        // according to sustained RPM, with overheating possible only at redline.
        if (rpm >= 6_000 && temperature >= 118) {
            overheated = true
            engineOn = false
            throttleHeld = false
            rpm = 0
            toast(R.string.ug_overheat)
        }
        saveState()
        render()
    }

    /** Higher-tier cars are expensive, but make every tap and passive tick more valuable. */
    private fun carIncomeMultiplier(): Double = when (activeCar) {
        0 -> 1.0
        1 -> 1.8
        2 -> 3.4
        else -> 5.0
    }

    private fun challengeTargetTaps() = 18 + (launchChallengeLevel - 1) * 2
    private fun challengeDurationSeconds() = 15 + (launchChallengeLevel - 1) / 3
    private fun challengeCashReward() =
        (750.0 * (1.0 + (launchChallengeLevel - 1) * 0.12) * carIncomeMultiplier()).toLong()
    private fun challengeRepReward() = 45 + (launchChallengeLevel - 1) * 6

    private fun showBriefcaseOffer() {
        val now = System.currentTimeMillis()
        if (now < briefcaseCooldownUntil || briefcaseRiskUntil > now || briefcaseRaidAt > 0L) return
        AlertDialog.Builder(this)
            .setTitle(R.string.ug_briefcase_title)
            .setMessage(R.string.ug_briefcase_offer)
            .setNegativeButton(R.string.ug_briefcase_leave, null)
            .setPositiveButton(R.string.ug_briefcase_take) { _, _ ->
                cash += 4_000L
                val takenAt = System.currentTimeMillis()
                briefcaseRiskUntil = takenAt + 15 * 60_000L
                // 72% total chance of a police raid during the next 15 minutes.
                briefcaseRaidAt = if (Random.nextInt(100) < 72) {
                    takenAt + Random.nextLong(45_000L, 15 * 60_000L)
                } else 0L
                briefcaseCooldownUntil = briefcaseRiskUntil + 15 * 60_000L
                statusMessage = 8
                saveState()
                render()
            }
            .show()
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
                engineOn = false
                throttleHeld = false
                lastRevAt = 0L
                rpm = 0
                eventCar.alpha = 0.62f
                render()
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

    private fun selectMenuTab(selected: Button) {
        navRide.setBackgroundResource(if (selected == navRide) R.drawable.clicker_button_cyan else R.drawable.clicker_button_dark)
        navTuning.setBackgroundResource(if (selected == navTuning) R.drawable.clicker_button_cyan else R.drawable.clicker_button_dark)
        navEvent.setBackgroundResource(if (selected == navEvent) R.drawable.clicker_button_cyan else R.drawable.clicker_button_dark)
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
        launchChallengeResultRes = 0
        launchChallengeResultUntil = 0L
        render()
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
                // Visual upgrades build street reputation immediately.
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
        val ownedCars = cars.indices.filter { owned[it] }
        if (ownedCars.size < 2) return
        activeCar = ownedCars.firstOrNull { it > activeCar } ?: ownedCars.first()
        resetEngineForCarChange()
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

    private fun randomRaidDelay(): Long {
        // Police attention scales smoothly with reputation:
        // 0 REP = ~10 min, 1,000 REP = ~5 min, 5,000+ REP = ~3 min.
        // Each target is an average, with a random +/- 1 minute variation.
        val averageDelay = when {
            rep <= 1_000 -> {
                val progress = rep.coerceAtLeast(0) / 1_000.0
                10.0 - progress * 5.0
            }
            rep <= 5_000 -> {
                val progress = (rep - 1_000) / 4_000.0
                5.0 - progress * 2.0
            }
            else -> 3.0
        }
        val averageMillis = (averageDelay * 60_000.0).toLong()
        val variationMillis = 60_000L
        val minDelay = (averageMillis - variationMillis).coerceAtLeast(60_000L)
        val maxDelay = averageMillis + variationMillis
        return Random.nextLong(minDelay, maxDelay + 1L)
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
        stageText.text = getString(R.string.ug_stage, bodyStages[activeCar], getString(R.string.ug_bodykit))
        // Preferred asset names: ug_car_01_stage_1 (stages 1–3).
        // Optional _on / _off variants control visible headlights from engine state only.
        val stageNumber = bodyStages[activeCar] + 1
        val ugArtName = "ug_car_${(activeCar + 1).toString().padStart(2, '0')}_stage_${stageNumber}"
        val legacyArtName = car.artPrefix + "_s" + bodyStages[activeCar]
        val lightSuffix = if (engineOn) "on" else "off"
        val lightCandidates = listOf(
            "${ugArtName}_${lightSuffix}",
            "${ugArtName}_lights_${lightSuffix}",
            "${ugArtName}_${if (engineOn) "lit" else "unlit"}",
            "${legacyArtName}_${lightSuffix}",
            "${legacyArtName}_lights_${lightSuffix}",
            "${legacyArtName}_${if (engineOn) "lit" else "unlit"}"
        )
        val lightArtId = lightCandidates.asSequence()
            .map { resources.getIdentifier(it, "drawable", packageName) }
            .firstOrNull { it != 0 } ?: 0
        val artId = listOf(ugArtName, legacyArtName).asSequence()
            .map { resources.getIdentifier(it, "drawable", packageName) }
            .firstOrNull { it != 0 } ?: 0
        val fallback = when (activeCar) {
            0 -> R.drawable.opel_corsa
            1 -> R.drawable.golf_gti
            2 -> R.drawable.nissan_350z
            else -> R.drawable.lancer_evo
        }
        carImage.setImageResource(when {
            lightArtId != 0 -> lightArtId
            artId != 0 -> artId
            else -> fallback
        })
        carImage.alpha = if (engineOn || lightArtId != 0) 1.0f else 0.78f

        val power = car.basePower + (engineLevels[activeCar] - 1) * 12 +
            (ecuLevels[activeCar] - 1) * 8 + turboLevels[activeCar] * 22
        powerText.text = getString(R.string.ug_power, power, engineLevels[activeCar],
            ecuLevels[activeCar], turboLevels[activeCar])
        rpmText.text = getString(R.string.ug_rpm, rpm)
        rpmProgress.progress = (rpm * 100 / 8_000).coerceIn(0, 100)
        rpmProgress.progressTintList = android.content.res.ColorStateList.valueOf(
            if (rpm >= 6_000) Color.rgb(255, 75, 82) else Color.rgb(0, 190, 220))
        // Keep the redline zone visible at all times, not only while revving.
        rpmRedZone.alpha = 1.0f
        rpmRedZone.bringToFront()
        rpmRedlineMarker.bringToFront()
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
        engineButton.text = getString(if (engineOn) R.string.ug_kill_engine else R.string.ug_start_engine)
        engineButton.isEnabled = raidState != 2 && (!overheated || engineOn)
        nosButton.isEnabled = true
        nosButton.text = if (System.currentTimeMillis() < nosUntil)
            getString(R.string.ug_nos_active) else getString(R.string.ug_nos)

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
        eventChallengeButton.isEnabled = when {
            launchChallengeActive -> false
            now < launchChallengeCooldownUntil -> false
            else -> engineOn && !overheated && raidState == 0
        }
        eventChallengeButton.alpha = if (eventChallengeButton.isEnabled || launchChallengeActive) 1f else 0.55f
        eventChallengeButton.text = when {
            launchChallengeActive -> getString(R.string.ug_event_challenge_active, challengeSeconds, launchChallengeTaps, challengeTargetTaps())
            now < launchChallengeCooldownUntil -> getString(
                R.string.ug_event_challenge_cooldown,
                ((launchChallengeCooldownUntil - now + 999L) / 1_000L).toInt()
            )
            else -> getString(R.string.ug_event_challenge_start)
        }

        val briefcaseSeconds = ((briefcaseRiskUntil - now + 999L) / 1_000L).coerceAtLeast(0L)
        briefcaseEventButton.isEnabled = now >= briefcaseCooldownUntil && briefcaseRiskUntil <= now && briefcaseRaidAt == 0L && raidState == 0
        briefcaseEventButton.text = when {
            briefcaseRiskUntil > now -> getString(R.string.ug_briefcase_risk_active, briefcaseSeconds / 60, briefcaseSeconds % 60)
            now < briefcaseCooldownUntil -> getString(R.string.ug_briefcase_cooldown, ((briefcaseCooldownUntil - now + 59_999L) / 60_000L).toInt())
            else -> getString(R.string.ug_briefcase_button)
        }
        eventText.text = when {
            raidState == 1 -> getString(R.string.ug_raid_warning)
            launchChallengeActive -> getString(R.string.ug_event_challenge_active, challengeSeconds, launchChallengeTaps, challengeTargetTaps())
            launchChallengeResultRes != 0 && now < launchChallengeResultUntil -> getString(launchChallengeResultRes)

            raidState == 2 -> getString(R.string.ug_wait_patrol)
            statusMessage == 1 -> getString(R.string.ug_overheat)
            statusMessage == 2 -> getString(R.string.ug_cooled)
            statusMessage == 3 -> getString(R.string.ug_raid_success)
            statusMessage == 4 -> getString(R.string.ug_raid_failed)
            statusMessage == 5 -> getString(R.string.ug_patrol_gone)
            statusMessage == 7 -> getString(R.string.ug_event_challenge_won)
            statusMessage == 8 -> getString(R.string.ug_briefcase_taken)
            briefcaseRiskUntil > now -> getString(R.string.ug_briefcase_risk_active, briefcaseSeconds / 60, briefcaseSeconds % 60)
            else -> getString(R.string.ug_challenge_level, launchChallengeLevel, challengeTargetTaps(), challengeCashReward(), challengeRepReward())
        }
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
        launchChallengeLevel = p.getInt("challenge_level", 1).coerceAtLeast(1)
        briefcaseRiskUntil = p.getLong("briefcase_risk_until", 0L)
        briefcaseRaidAt = p.getLong("briefcase_raid_at", 0L)
        briefcaseCooldownUntil = p.getLong("briefcase_cooldown_until", 0L)
        activeCar = p.getInt("active_car", 0).coerceIn(0, 3)
        for (i in 0..3) {
            owned[i] = p.getBoolean("owned_" + i, i == 0)
            engineLevels[i] = p.getInt("engine_" + i, 1).coerceIn(1, 10)
            ecuLevels[i] = p.getInt("ecu_" + i, 1).coerceIn(1, 10)
            turboLevels[i] = p.getInt("turbo_" + i, 0).coerceIn(0, 10)
            nosLevels[i] = p.getInt("nos_" + i, 0).coerceIn(0, 1)
            bodyStages[i] = p.getInt("body_" + i, 0).coerceIn(0, 2)
            coolingLevels[i] = p.getInt("cooling_" + i, 0).coerceIn(0, 10)
        }
        if (!owned[activeCar]) activeCar = 0
    }

    /** One-time import from the original clicker_final save; the old save is never modified. */
    private fun migrateLegacyClickerState(target: android.content.SharedPreferences) {
        val legacy = getSharedPreferences("clicker_final", MODE_PRIVATE)
        if (!legacy.contains("money") && !legacy.contains("carLevel")) return
        val oldCarLevel = legacy.getInt("carLevel", 0).coerceIn(0, 3)
        val edit = target.edit()
        edit.putLong("cash", legacy.getInt("money", 250).toLong().coerceAtLeast(0L))
        edit.putInt("active_car", oldCarLevel)
        for (i in 0..3) {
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
            putInt("challenge_level", launchChallengeLevel)
            putLong("briefcase_risk_until", briefcaseRiskUntil)
            putLong("briefcase_raid_at", briefcaseRaidAt)
            putLong("briefcase_cooldown_until", briefcaseCooldownUntil)
            putInt("active_car", activeCar)
            for (i in 0..3) {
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