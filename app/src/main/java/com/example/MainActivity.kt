package com.example

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.DeepSpaceDark
import com.example.ui.theme.NebulaViolet
import com.example.ui.theme.NebulaPink
import com.example.ui.theme.StarCyan
import com.example.ui.theme.CosmicOrange
import com.example.ui.theme.CardBackground
import com.example.ui.theme.PanelBackground
import com.example.ui.theme.TextLight
import com.example.ui.theme.TextMuted
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Enable Edge-to-Edge display to draw behind system bars
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    SpaceEscapeRunnerScreen(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }
    }
}

// Data class representing a floating score boost animation text
data class FloatingText(
    val id: Long,
    val text: String,
    val offset: Offset,
    val color: Color
)

@Composable
fun SpaceEscapeRunnerScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Game Core States
    var isRunning by remember { mutableStateOf(false) }
    var currentScore by remember { mutableStateOf(0) }
    var highScore by remember { mutableStateOf(0) }
    var isShieldActive by remember { mutableStateOf(false) }
    var activeManeuverCount by remember { mutableStateOf(0) }

    // Load high score when app starts (SharedPreferences functions as Android's local key-value store, equivalent to AsyncStorage)
    LaunchedEffect(Unit) {
        val sharedPrefs = context.getSharedPreferences("SpaceEscapePrefs", android.content.Context.MODE_PRIVATE)
        highScore = sharedPrefs.getInt("high_score", 0)
    }

    // Helper to update high score both in state and in local storage (SharedPreferences / AsyncStorage)
    val updateHighScore = { score: Int ->
        if (score > highScore) {
            highScore = score
            val sharedPrefs = context.getSharedPreferences("SpaceEscapePrefs", android.content.Context.MODE_PRIVATE)
            sharedPrefs.edit().putInt("high_score", score).apply()
        }
    }

    // Spaceship and Asteroid coordinates (beginner-friendly normalized 0f to 1f)
    var spaceshipX by remember { mutableStateOf(0.5f) }
    var asteroidX by remember { mutableStateOf(0.5f) }
    var asteroidY by remember { mutableStateOf(0.0f) }
    var isGameOver by remember { mutableStateOf(false) }
    var lastFinalScore by remember { mutableStateOf(0) }

    // List of floating score popups
    var floatingTexts by remember { mutableStateOf(listOf<FloatingText>()) }

    // Spaceship Visual States
    val infiniteTransition = rememberInfiniteTransition(label = "SpaceAnimations")
    
    // Smooth infinite rotation for meteor warning indicator
    val warningRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "WarningRotation"
    )

    // Breathing scale animation for the title and glowing cards
    val breatheScale by infiniteTransition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "BreatheScale"
    )

    // Ship hover/levitation animation
    val shipHoverY by infiniteTransition.animateFloat(
        initialValue = -8f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = EaseInOutQuad),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ShipHoverY"
    )

    // Game Loop / Physics Engine
    LaunchedEffect(isRunning) {
        if (isRunning) {
            currentScore = 0
            isShieldActive = false
            activeManeuverCount = 0
            spaceshipX = 0.5f
            asteroidX = Random.nextFloat()
            asteroidY = 0.0f
            isGameOver = false

            // Game ticker updates at approximately 60 frames per second
            while (isRunning) {
                delay(16) // ~16 milliseconds delay per physics frame

                // Dynamically calculate asteroid speed based on current score to ramp up challenge!
                // It starts at a base speed of 0.008 per frame and accelerates.
                val baseSpeed = 0.008f
                val difficultyModifier = (currentScore / 10000f).coerceAtMost(0.012f)
                val currentSpeed = baseSpeed + difficultyModifier
                
                // Keep falling continuously from top
                asteroidY += currentSpeed

                // Slow steady background score increment for surviving
                currentScore += 1
                updateHighScore(currentScore)

                // When asteroid reaches the bottom of the card (Y Ratio >= 1.0f)
                if (asteroidY >= 1.0f) {
                    // Reset to the top with a new random horizontal coordinate (X Ratio)
                    asteroidY = 0.0f
                    asteroidX = Random.nextFloat()

                    // Increase score for a successful evasion
                    currentScore += 100
                    updateHighScore(currentScore)

                    // Display a rewarding floating indicator
                    floatingTexts = floatingTexts + FloatingText(
                        id = System.currentTimeMillis() + Random.nextInt(),
                        text = "EVADED +100",
                        offset = Offset(0f, 60f),
                        color = StarCyan
                    )
                }

                // --- COLLISION DETECTION LOGIC ---
                // Spaceship resides vertically around y = 0.85f.
                // We check if the asteroid has descended into the ship's vertical bounding zone (0.80f to 0.92f).
                if (asteroidY >= 0.80f && asteroidY <= 0.92f) {
                    // Compute horizontal distance difference
                    val distanceX = kotlin.math.abs(spaceshipX - asteroidX)

                    // Collision tolerance threshold (14% horizontal overlap)
                    if (distanceX < 0.14f) {
                        if (isShieldActive) {
                            // Energy shield deflects the meteor!
                            isShieldActive = false
                            asteroidY = 0.0f
                            asteroidX = Random.nextFloat() // Spawn new meteor safely

                            floatingTexts = floatingTexts + FloatingText(
                                id = System.currentTimeMillis() + Random.nextInt(),
                                text = "SHIELD DEFLECTED!",
                                offset = Offset(0f, -40f),
                                color = StarCyan
                            )
                        } else {
                            // Critical collision impact!
                            lastFinalScore = currentScore
                            isGameOver = true
                            isRunning = false // Stops the game loop instantly
                        }
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        DeepSpaceDark,
                        CardBackground,
                        DeepSpaceDark
                    )
                )
            )
    ) {
        // 1. Dynamic Interactive Starfield Background
        StarfieldBackground(isRunning = isRunning)

        // 2. Main Content Column
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            
            // --- HEADER: TITLE ---
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .testTag("header_group")
            ) {
                // High-fidelity glowing rocket launcher card
                Box(
                    modifier = Modifier
                        .scale(breatheScale)
                        .background(CardBackground, RoundedCornerShape(24.dp))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(24.dp))
                        .padding(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.RocketLaunch,
                        contentDescription = "Rocket Icon",
                        tint = StarCyan,
                        modifier = Modifier.size(28.dp)
                    )
                }
                
                Spacer(modifier = Modifier.height(12.dp))

                // Bold metallic-gradient display typography title
                Text(
                    text = "SPACE ESCAPE\nRUNNER",
                    style = TextStyle(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White, Color(0xFF94A3B8))
                        )
                    ),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = (-1.5).sp,
                    lineHeight = 30.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("app_title")
                )
                
                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "GALACTIC SECTOR 7-G",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    letterSpacing = 2.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // --- HERO VISUAL / GAME AREA CARD ---
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                // Outer glowing decorative border
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                        .border(
                            width = if (isRunning) 2.dp else 1.dp,
                            brush = Brush.linearGradient(
                                colors = if (isRunning) {
                                    if (isShieldActive) {
                                        listOf(StarCyan, NebulaViolet, StarCyan)
                                    } else {
                                        listOf(CosmicOrange, NebulaPink, CosmicOrange)
                                    }
                                } else {
                                    listOf(NebulaViolet.copy(alpha = 0.5f), Color.Transparent)
                                }
                            ),
                            shape = RoundedCornerShape(24.dp)
                        )
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(PanelBackground)
                            .testTag("game_logo_card")
                            .pointerInput(isRunning) {
                                if (isRunning) {
                                    detectTapGestures { offset ->
                                        // Set spaceship coordinate based on where the player tapped horizontally
                                        val clickedRatio = offset.x / size.width
                                        spaceshipX = clickedRatio.coerceIn(0.08f, 0.92f)
                                    }
                                }
                            }
                    ) {
                        val widthPx = constraints.maxWidth
                        val heightPx = constraints.maxHeight
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val widthDp = with(density) { widthPx.toDp() }
                        val heightDp = with(density) { heightPx.toDp() }

                        // The generated background game asset
                        Image(
                            painter = painterResource(id = R.drawable.img_space_runner),
                            contentDescription = "Futuristic spaceship escaping cosmic vortex",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("game_logo")
                                .offset(y = if (isRunning) shipHoverY.dp else 0.dp)
                        )

                        // Semi-transparent overlay to keep text readable
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.75f)
                                        )
                                    )
                                )
                        )

                        // --- FALLING ASTEROID ---
                        if (isRunning) {
                            val asteroidXOffset = (asteroidX * widthDp.value).dp
                            val asteroidYOffset = (asteroidY * heightDp.value).dp

                            Box(
                                modifier = Modifier
                                    .offset(x = asteroidXOffset - 20.dp, y = asteroidYOffset - 20.dp)
                                    .size(40.dp)
                                    .background(
                                        brush = Brush.radialGradient(
                                            colors = listOf(CosmicOrange, CosmicOrange.copy(alpha = 0.4f), Color.Transparent)
                                        ),
                                        shape = CircleShape
                                    )
                                    .border(2.dp, CosmicOrange, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .background(NebulaPink, CircleShape)
                                )
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Meteor Warning Icon",
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }

                        // --- SPACESHIP ---
                        if (isRunning) {
                            val spaceshipXOffset = (spaceshipX * widthDp.value).dp
                            val spaceshipYOffset = (0.85f * heightDp.value).dp

                            Box(
                                modifier = Modifier
                                    .offset(x = spaceshipXOffset - 24.dp, y = spaceshipYOffset - 24.dp)
                                    .size(48.dp)
                                    .scale(breatheScale),
                                contentAlignment = Alignment.Center
                            ) {
                                // --- PROCEDURAL SPACESHIP (Shapes and Colors Only) ---
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // 1. Left Wing Fin
                                    Box(
                                        modifier = Modifier
                                            .offset(x = (-12).dp, y = 4.dp)
                                            .size(8.dp, 20.dp)
                                            .background(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(NebulaViolet, Color.Black)
                                                ),
                                                shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 6.dp)
                                            )
                                    )

                                    // 2. Right Wing Fin
                                    Box(
                                        modifier = Modifier
                                            .offset(x = 12.dp, y = 4.dp)
                                            .size(8.dp, 20.dp)
                                            .background(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(NebulaViolet, Color.Black)
                                                ),
                                                shape = RoundedCornerShape(topEnd = 4.dp, bottomEnd = 6.dp)
                                            )
                                    )

                                    // 3. Main Rocket Fusion Body
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp, 36.dp)
                                            .background(
                                                brush = Brush.verticalGradient(
                                                    colors = if (isShieldActive) {
                                                        listOf(StarCyan, NebulaViolet)
                                                    } else {
                                                        listOf(NebulaPink, NebulaViolet)
                                                    }
                                                ),
                                                shape = RoundedCornerShape(
                                                    topStart = 9.dp,
                                                    topEnd = 9.dp,
                                                    bottomStart = 3.dp,
                                                    bottomEnd = 3.dp
                                                )
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = Color.White.copy(alpha = 0.5f),
                                                shape = RoundedCornerShape(
                                                    topStart = 9.dp,
                                                    topEnd = 9.dp,
                                                    bottomStart = 3.dp,
                                                    bottomEnd = 3.dp
                                                )
                                            )
                                    )

                                    // 4. Glowing Neon Pilot Cockpit Canopy
                                    Box(
                                        modifier = Modifier
                                            .offset(y = (-6).dp)
                                            .size(6.dp, 10.dp)
                                            .background(Color.White, CircleShape)
                                            .border(1.dp, StarCyan, CircleShape)
                                    )

                                    // 5. Thruster Flame Effect
                                    Box(
                                        modifier = Modifier
                                            .offset(y = 20.dp)
                                            .size(8.dp, 16.dp)
                                            .background(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(CosmicOrange, Color.Transparent)
                                                ),
                                                shape = RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp)
                                            )
                                    )
                                }

                                // Active protective shield ring around the spaceship
                                if (isShieldActive) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .border(2.dp, StarCyan, CircleShape)
                                    )
                                }
                            }
                        }

                        // Shield Bubble Effect Layer
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isShieldActive,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut(),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .border(3.dp, StarCyan.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                            ) {
                                Text(
                                    text = "SHIELD ACTIVE",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = StarCyan,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(12.dp)
                                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        // Dynamic Obstacle / Warning alert when running
                        if (isRunning) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .background(
                                            Color.Black.copy(alpha = 0.7f),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .border(1.dp, CosmicOrange, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = "Danger Icon",
                                        tint = CosmicOrange,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .rotate(warningRotation)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "METEORS DETECTED",
                                        color = CosmicOrange,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }

                        // --- COMPREHENSIVE GAME OVER SCREEN OVERLAY ---
                        if (isGameOver) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.9f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = "Crashed Icon",
                                        tint = Color.Red,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .scale(breatheScale)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "CRITICAL COLLISION",
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color.Red
                                    )
                                    Text(
                                        text = "YOUR SHIP WAS PULVERIZED",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = TextMuted,
                                        letterSpacing = 1.5.sp,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    
                                    Text(
                                        text = "FINAL SCORE",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextMuted,
                                        fontFamily = FontFamily.SansSerif
                                    )
                                    Text(
                                        text = String.format("%05d", lastFinalScore),
                                        fontSize = 42.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = StarCyan,
                                        fontStyle = FontStyle.Italic
                                    )

                                    Spacer(modifier = Modifier.height(24.dp))

                                    Button(
                                        onClick = {
                                            isGameOver = false
                                            isRunning = true
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = NebulaViolet,
                                            contentColor = DeepSpaceDark
                                        ),
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier
                                            .fillMaxWidth(0.8f)
                                            .height(52.dp)
                                    ) {
                                        Text(
                                            text = "RESTART MISSION",
                                            fontWeight = FontWeight.Black,
                                            fontSize = 14.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                        }

                        // Active Mission Status Banner
                        if (!isGameOver) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (isRunning) "FLIGHT STATE: ESCAPING" else "LAUNCH READINESS: SECURED",
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isRunning) CosmicOrange else StarCyan,
                                    modifier = Modifier
                                        .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Render Floating Score Text popups
                floatingTexts.forEach { popup ->
                    AnimatedFloatingText(popup = popup) {
                        // Remove the floating text once the animation finishes to keep memory clean
                        floatingTexts = floatingTexts.filter { it.id != popup.id }
                    }
                }
            }

            // --- SCOREBOARD / STATS HUB ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(20.dp))
                    .padding(vertical = 12.dp, horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Current Score Column
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "CURRENT SCORE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = StarCyan,
                        letterSpacing = 1.5.sp,
                        fontFamily = FontFamily.SansSerif,
                        modifier = Modifier.testTag("current_score_card")
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = String.format("%05d", currentScore),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        fontStyle = FontStyle.Italic,
                        color = Color.White,
                        modifier = Modifier.testTag("score_display")
                    )
                }
                
                // Vertical Slate Divider
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(36.dp)
                        .background(Color(0xFF1E293B))
                )

                // High Score Column
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "HIGH SCORE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = NebulaPink,
                        letterSpacing = 1.5.sp,
                        fontFamily = FontFamily.SansSerif,
                        modifier = Modifier.testTag("high_score_card")
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = String.format("%05d", highScore),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        fontStyle = FontStyle.Italic,
                        color = Color.White,
                        modifier = Modifier.testTag("high_score_display")
                    )
                }
            }

            // --- CONTROLS SECTION ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isRunning) {
                    // Start Mission Button (Tailwind: bg-cyan-500 rounded-3xl h-16)
                    Button(
                        onClick = { isRunning = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .testTag("start_game_button"),
                        shape = RoundedCornerShape(32.dp), // Perfect matching for rounded-3xl
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NebulaViolet, // Cyan-500
                            contentColor = DeepSpaceDark // Slate-950
                        ),
                        elevation = ButtonDefaults.buttonElevation(
                            defaultElevation = 8.dp,
                            pressedElevation = 2.dp
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play Icon",
                                tint = DeepSpaceDark,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "START MISSION",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.5.sp
                            )
                        }
                    }

                    // Secondary Ranks and Config Buttons Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Ranks Button
                        Button(
                            onClick = {
                                Toast.makeText(context, "Opening Galactic Leaderboards...", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CardBackground,
                                contentColor = TextLight
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Leaderboard,
                                    contentDescription = "Leaderboard Icon",
                                    tint = TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "RANKS",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }

                        // Config Button
                        Button(
                            onClick = {
                                Toast.makeText(context, "Opening Sector Configuration...", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CardBackground,
                                contentColor = TextLight
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Config Icon",
                                    tint = TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "CONFIG",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }
                    }
                } else {
                    // Tactical Flight Navigation Controls Row (Left / Right)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Move Left Button
                        Button(
                            onClick = {
                                spaceshipX = (spaceshipX - 0.12f).coerceIn(0.08f, 0.92f)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("move_left_button")
                                .border(1.dp, NebulaViolet.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CardBackground,
                                contentColor = NebulaViolet
                            )
                        ) {
                            Text(
                                text = "◀ MOVE LEFT",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.5.sp
                            )
                        }

                        // Move Right Button
                        Button(
                            onClick = {
                                spaceshipX = (spaceshipX + 0.12f).coerceIn(0.08f, 0.92f)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("move_right_button")
                                .border(1.dp, NebulaViolet.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CardBackground,
                                contentColor = NebulaViolet
                            )
                        ) {
                            Text(
                                text = "MOVE RIGHT ▶",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Active Game Actions Row (Dodge / Shield)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Dodge Asteroid (Action Button 1)
                        Button(
                            onClick = {
                                activeManeuverCount++
                                // Intelligent Escape Pod auto-dodge: Dash to the opposite side of the falling asteroid!
                                val safeX = if (asteroidX < 0.5f) {
                                    Random.nextFloat() * 0.35f + 0.58f // Safe Right sector
                                } else {
                                    Random.nextFloat() * 0.35f + 0.08f // Safe Left sector
                                }
                                spaceshipX = safeX

                                currentScore += 50
                                updateHighScore(currentScore)
                                
                                // Spawn floating text popup above the center of the card
                                val randomX = Random.nextFloat() * 160f - 80f
                                val randomY = Random.nextFloat() * 80f - 40f
                                floatingTexts = floatingTexts + FloatingText(
                                    id = System.currentTimeMillis() + Random.nextInt(),
                                    text = "DASHED +50",
                                    offset = Offset(randomX, randomY),
                                    color = StarCyan
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("dodge_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CosmicOrange,
                                contentColor = TextLight
                            )
                        ) {
                            Text(
                                text = "DODGE METEOR",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        // Activate Shield (Action Button 2)
                        Button(
                            onClick = {
                                if (!isShieldActive) {
                                    isShieldActive = true
                                    floatingTexts = floatingTexts + FloatingText(
                                        id = System.currentTimeMillis() + Random.nextInt(),
                                        text = "SHIELD ACTIVATED",
                                        offset = Offset(0f, -40f),
                                        color = StarCyan
                                    )
                                } else {
                                    Toast.makeText(context, "Shield already fully operational!", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("shield_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isShieldActive) PanelBackground else NebulaViolet,
                                contentColor = if (isShieldActive) TextMuted else StarCyan
                            ),
                            border = if (isShieldActive) null else borderStrokeForScore(isHigh = false, isRunning = true)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "Shield Icon",
                                    tint = if (isShieldActive) TextMuted else StarCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "SHIELD CHG",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    // Emergency Abort (Abort Game / Stop Button)
                    Button(
                        onClick = {
                            isRunning = false
                            Toast.makeText(
                                context,
                                "Flight aborted! Final Score: $currentScore",
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("abort_button")
                            .border(1.dp, Color.Red.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = Color.Red
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop Flight",
                                tint = Color.Red,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "EMERGENCY ABORT FLIGHT",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

// Helper to provide nice cosmic borders to cards
@Composable
fun borderStrokeForScore(isHigh: Boolean, isRunning: Boolean = false): androidx.compose.foundation.BorderStroke {
    return androidx.compose.foundation.BorderStroke(
        width = 1.dp,
        brush = Brush.linearGradient(
            colors = if (isHigh) {
                listOf(NebulaPink.copy(alpha = 0.7f), NebulaViolet.copy(alpha = 0.2f))
            } else if (isRunning) {
                listOf(StarCyan, NebulaViolet.copy(alpha = 0.4f))
            } else {
                listOf(TextMuted.copy(alpha = 0.2f), Color.Transparent)
            }
        )
    )
}

// Star structure for background starfield
data class Star(
    val xRatio: Float,
    val yRatio: Float,
    val size: Float,
    val speed: Float,
    val baseAlpha: Float
)

// 1. Dynamic Interactive Starfield Background Component
@Composable
fun StarfieldBackground(isRunning: Boolean) {
    val stars = remember {
        List(40) {
            Star(
                xRatio = Random.nextFloat(),
                yRatio = Random.nextFloat(),
                size = Random.nextFloat() * 3f + 1.5f,
                speed = Random.nextFloat() * 1.5f + 0.3f,
                baseAlpha = Random.nextFloat() * 0.6f + 0.4f
            )
        }
    }

    // Dynamic animation tick that continuously runs
    val infiniteTransition = rememberInfiniteTransition(label = "StarfieldTicker")
    val translationFactor by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(40000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "StarMovement"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height

        stars.forEach { star ->
            // If running, make the stars drift faster to simulate high-speed travel
            val movementSpeedMultiplier = if (isRunning) 5f else 1f
            val deltaY = translationFactor * star.speed * movementSpeedMultiplier
            
            // Calculate pixel positions with warping wrapped margins
            val x = (star.xRatio * width)
            val y = ((star.yRatio * height) + deltaY) % height

            // Draw glowing star points
            drawCircle(
                color = StarCyan.copy(alpha = star.baseAlpha),
                radius = star.size,
                center = Offset(x, y)
            )
        }
    }
}

// 2. Animated Floating Popup Component (+50 PTS)
@Composable
fun AnimatedFloatingText(popup: FloatingText, onFinished: () -> Unit) {
    val animState = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // Slide up and fade out over 800ms
        animState.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 800, easing = EaseOutQuad)
        )
        onFinished()
    }

    val alpha = 1f - animState.value
    val scale = 0.8f + (animState.value * 0.4f)
    val floatOffset = animState.value * -70f // drift upwards

    Box(
        modifier = Modifier
            .fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = popup.text,
            color = popup.color.copy(alpha = alpha),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .offset(x = popup.offset.x.dp, y = (popup.offset.y + floatOffset).dp)
                .scale(scale)
                .background(Color.Black.copy(alpha = 0.5f * alpha), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )
    }
}
