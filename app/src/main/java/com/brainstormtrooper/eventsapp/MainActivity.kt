package com.brainstormtrooper.eventsapp

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.brainstormtrooper.eventsapp.ui.theme.EventsAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val BASE_URL = "https://script.google.com/macros/s/AKfycbyfpKyfRwVh5bthSRyheAuZywVYpdb1v33uzNLrkbMtWijI1Xl2wgDgnV_cZ6HthvMM/exec"
private const val API_NOT_CONFIGURED_MESSAGE = "API base URL is missing. Update src/Api/Api.js with a valid endpoint."
private const val NETWORK_ERROR_MESSAGE = "Unable to reach server. Please try again."
private const val APPS_SCRIPT_NO_RETURN_TEXT = "The script completed but did not return anything."

private val isApiConfigured: Boolean = BASE_URL.startsWith("http")

data class StudentModel(
    val userId: String = "",
    val name: String,
    val role: String,
    val email: String,
    val password: String
)

data class EventModel(
    val eventId: String,
    val title: String,
    val shortDesc: String,
    val longDesc: String,
    val outcome: String,
    val deadline: String,
    val registered: Int = 0
)

sealed class RootRoute(val route: String) {
    object Login : RootRoute("login")
    object Signup : RootRoute("signup")
    object Student : RootRoute("student")
    object Admin : RootRoute("admin")
}

sealed class StudentRoute(val route: String) {
    object Home : StudentRoute("studenthome")
    object Registered : StudentRoute("registered")
}

sealed class AdminRoute(val route: String) {
    object Home : AdminRoute("adminhome")
    object Create : AdminRoute("createevent")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EventsAppTheme {
                EventsApp()
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun EventsApp() {
    val navController = rememberNavController()
    var currentUser by remember { mutableStateOf<StudentModel?>(null) }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val title = when (currentRoute) {
        RootRoute.Login.route -> "Login"
        RootRoute.Signup.route -> "Signup"
        RootRoute.Admin.route -> "Admin"
        RootRoute.Student.route -> "Student"
        else -> "EventsApp"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, color = Color.White) },
                actions = {
                    if (currentRoute == RootRoute.Admin.route || currentRoute == RootRoute.Student.route) {
                        TextButton(onClick = {
                            currentUser = null
                            navController.navigate(RootRoute.Login.route) {
                                popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                                launchSingleTop = true
                            }
                        }) {
                            Text("Logout", color = Color.White)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF3B82F6))
            )
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = RootRoute.Login.route,
            modifier = Modifier.padding(paddingValues)
        ) {
            composable(RootRoute.Login.route) {
                LoginScreen(
                    onNavigateSignup = { navController.navigate(RootRoute.Signup.route) },
                    onLoginSuccess = { user ->
                        currentUser = user
                        if (normalizeRole(user.role) == "admin") {
                            navController.navigate(RootRoute.Admin.route) {
                                popUpTo(RootRoute.Login.route) { inclusive = true }
                            }
                        } else {
                            navController.navigate(RootRoute.Student.route) {
                                popUpTo(RootRoute.Login.route) { inclusive = true }
                            }
                        }
                    }
                )
            }

            composable(RootRoute.Signup.route) {
                SignupScreen(onNavigateLogin = {
                    navController.navigate(RootRoute.Login.route) {
                        popUpTo(RootRoute.Signup.route) { inclusive = true }
                    }
                })
            }

            composable(RootRoute.Admin.route) {
                currentUser?.let { AdminTabs() }
            }

            composable(RootRoute.Student.route) {
                currentUser?.let { StudentTabs(student = it) }
            }
        }
    }
}

@Composable
private fun LoginScreen(
    onNavigateSignup: () -> Unit,
    onLoginSuccess: (StudentModel) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("user") }
    var loading by remember { mutableStateOf(false) }

    GradientBackground {
        CardContainer {
            Text("Login", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Spacer(modifier = Modifier.height(24.dp))

            AppTextField(value = email, onValueChange = { email = it.trim() }, label = "Email")
            Spacer(modifier = Modifier.height(12.dp))
            AppTextField(
                value = password,
                onValueChange = { password = it },
                label = "Password",
                isPassword = true
            )
            Spacer(modifier = Modifier.height(12.dp))

            RoleSelector(
                selectedRole = role,
                onRoleChange = { role = it }
            )

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    if (loading) return@Button
                    if (email.isBlank() || password.isBlank()) {
                        toast(context, "Please enter email and password")
                        return@Button
                    }

                    scope.launch {
                        loading = true
                        try {
                            val users = ApiClient.getUsers()
                            val foundUser = users.firstOrNull {
                                it.email.lowercase() == email.lowercase()
                            }

                            if (foundUser == null) {
                                toast(context, "Student not found. Please sign up.")
                                return@launch
                            }

                            // Check password without spaces
                            if (foundUser.password.trim() != password.trim()) {
                                toast(context, "Incorrect password. Please try again.")
                                return@launch
                            }

                            // Check role mismatch
                            if (normalizeRole(foundUser.role) != normalizeRole(role)) {
                                toast(context, "Logged in as ${foundUser.role}. Please select the correct role.")
                                return@launch
                            }

                            onLoginSuccess(foundUser)
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Something went wrong")
                        } finally {
                            loading = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text("Login")
                }
            }

            TextButton(onClick = onNavigateSignup) {
                Text("Don't have an account? Sign Up", color = Color(0xFFFFD54F))
            }
        }
    }
}

@Composable
private fun SignupScreen(onNavigateLogin: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("user") }
    var loading by remember { mutableStateOf(false) }

    GradientBackground {
        CardContainer {
            Text("SignUp", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Spacer(modifier = Modifier.height(24.dp))

            AppTextField(value = name, onValueChange = { name = it }, label = "Full Name")
            Spacer(modifier = Modifier.height(12.dp))

            RoleSelector(
                selectedRole = role,
                onRoleChange = { role = it }
            )

            Spacer(modifier = Modifier.height(12.dp))
            AppTextField(value = email, onValueChange = { email = it.trim() }, label = "Email")
            Spacer(modifier = Modifier.height(12.dp))
            AppTextField(
                value = password,
                onValueChange = { password = it },
                label = "Password",
                isPassword = true
            )
            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    if (loading) return@Button
                    if (name.isBlank() || email.isBlank() || password.isBlank()) {
                        toast(context, "Please fill all required fields")
                        return@Button
                    }

                    scope.launch {
                        loading = true
                        try {
                            val response = ApiClient.signupUser(
                                mapOf(
                                    "userId" to "U${System.currentTimeMillis()}",
                                    "name" to name,
                                    "role" to role,
                                    "email" to email.lowercase(),
                                    "password" to password
                                )
                            )

                            if (response.optString("status") == "success") {
                                toast(context, "Signup Successful!")
                                onNavigateLogin()
                            } else {
                                toast(context, response.optString("message", "Signup failed"))
                            }
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Signup failed")
                        } finally {
                            loading = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text("Create Account")
                }
            }

            TextButton(onClick = onNavigateLogin) {
                Text("Already have an account? Login", color = Color(0xFFFFD54F))
            }
        }
    }
}

@Composable
private fun AdminTabs() {
    val navController = rememberNavController()
    val tabItems = listOf(AdminRoute.Home, AdminRoute.Create)
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .shadow(10.dp, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(Color.White)
            ) {
                NavigationBar(containerColor = Color.Transparent) {
                    tabItems.forEach { route ->
                        val selected = currentRoute == route.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(route.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                val icon = when (route) {
                                    is AdminRoute.Home -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
                                    is AdminRoute.Create -> if (selected) Icons.Filled.AddCircle else Icons.Filled.AddCircleOutline
                                }
                                Icon(icon, contentDescription = null)
                            },
                            label = {
                                Text(if (route is AdminRoute.Home) "Dashboard" else "Create")
                            }
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = AdminRoute.Home.route,
            modifier = Modifier.padding(paddingValues)
        ) {
            composable(AdminRoute.Home.route) { AdminHomeScreen() }
            composable(AdminRoute.Create.route) { CreateEventScreen() }
        }
    }
}

@Composable
private fun StudentTabs(student: StudentModel) {
    val navController = rememberNavController()
    val tabItems = listOf(StudentRoute.Home, StudentRoute.Registered)
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .shadow(10.dp, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(Color.White)
            ) {
                NavigationBar(containerColor = Color.Transparent) {
                    tabItems.forEach { route ->
                        val selected = currentRoute == route.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(route.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                val icon = when (route) {
                                    is StudentRoute.Home -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
                                    is StudentRoute.Registered -> if (selected) Icons.Filled.CheckCircle else Icons.Filled.CheckCircleOutline
                                }
                                Icon(icon, contentDescription = null)
                            },
                            label = {
                                Text(if (route is StudentRoute.Home) "Home" else "Registered")
                            }
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = StudentRoute.Home.route,
            modifier = Modifier.padding(paddingValues)
        ) {
            composable(StudentRoute.Home.route) { StudentHomeScreen(student) }
            composable(StudentRoute.Registered.route) { StudentRegisteredScreen(student) }
        }
    }
}

@Composable
private fun AdminHomeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    val events = remember { mutableStateListOf<EventModel>() }
    var activeIndex by remember { mutableIntStateOf(-1) }

    fun fetchEvents() {
        scope.launch {
            loading = true
            try {
                val fetched = ApiClient.getEvents().sortedByDescending { it.deadline }
                events.clear()
                events.addAll(fetched)
            } catch (e: Exception) {
                toast(context, e.message ?: "Failed to load events")
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { fetchEvents() }

    GradientBackground(colors = listOf(Color(0xFF0F2027), Color(0xFF1C1F2B))) {
        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFF3B82F6))
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(20.dp)) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Admin Home", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                        IconButton(onClick = { fetchEvents() }) { Icon(Icons.Default.Refresh, null, tint = Color.White) }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                itemsIndexed(events) { index, event ->
                    EventExpandableCard(
                        event = event,
                        expanded = activeIndex == index,
                        showRegisterButton = false,
                        onToggle = { activeIndex = if (activeIndex == index) -1 else index }
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }
        }
    }
}

@Composable
private fun CreateEventScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var shortDesc by remember { mutableStateOf("") }
    var longDesc by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf("") }
    var deadline by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    GradientBackground {
        LazyColumn(contentPadding = PaddingValues(24.dp)) {
            item {
                CardContainer {
                    Text("Create Event", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    Spacer(modifier = Modifier.height(20.dp))
                    AppTextField(title, { title = it }, "Event Title")
                    Spacer(modifier = Modifier.height(12.dp))
                    AppTextField(shortDesc, { shortDesc = it }, "Short Description")
                    Spacer(modifier = Modifier.height(12.dp))
                    AppTextField(longDesc, { longDesc = it }, "Long Description")
                    Spacer(modifier = Modifier.height(12.dp))
                    AppTextField(outcome, { outcome = it }, "Outcome")
                    Spacer(modifier = Modifier.height(12.dp))
                    AppTextField(deadline, { deadline = it }, "Deadline (YYYY-MM-DD)")
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = {
                            if (loading) return@Button
                            scope.launch {
                                loading = true
                                try {
                                    val response = ApiClient.createEvent(mapOf(
                                        "eventId" to "E${System.currentTimeMillis()}",
                                        "title" to title,
                                        "shortDesc" to shortDesc,
                                        "longDesc" to longDesc,
                                        "outcome" to outcome,
                                        "deadline" to deadline
                                    ))
                                    if (response.optString("status") == "success") {
                                        toast(context, "Created!")
                                        title = ""; shortDesc = ""; longDesc = ""; outcome = ""; deadline = ""
                                    } else toast(context, "Failed")
                                } catch (e: Exception) { toast(context, "Error") }
                                finally { loading = false }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        if (loading) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                        else Text("Post Event")
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentHomeScreen(student: StudentModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    val events = remember { mutableStateListOf<EventModel>() }
    val registeredIds = remember { mutableStateListOf<String>() }
    val registeringIds = remember { mutableStateListOf<String>() }
    var activeIndex by remember { mutableIntStateOf(-1) }

    fun fetch() {
        scope.launch {
            loading = true
            try {
                val fetched = ApiClient.getEvents()
                events.clear(); events.addAll(fetched)

                val serverRegistered = try {
                    ApiClient.getRegisteredEvents(student.email)
                } catch (_: Exception) {
                    emptyList()
                }

                val pref = context.getSharedPreferences("events", Context.MODE_PRIVATE)
                val raw = pref.getString("reg_${student.email}", "[]") ?: "[]"
                val arr = JSONArray(raw)
                registeredIds.clear()
                for (i in 0 until arr.length()) {
                    val normalized = arr.getString(i).trim().lowercase()
                    if (normalized.isNotBlank() && !registeredIds.contains(normalized)) {
                        registeredIds.add(normalized)
                    }
                }

                serverRegistered.forEach { registeredEvent ->
                    val key = registrationKey(registeredEvent)
                    if (key.isNotBlank() && !registeredIds.contains(key)) {
                        registeredIds.add(key)
                    }
                }

                pref.edit {
                    putString("reg_${student.email}", JSONArray(registeredIds).toString())
                }
            } catch (e: Exception) { toast(context, "Error loading") }
            finally { loading = false }
        }
    }

    LaunchedEffect(Unit) { fetch() }

    GradientBackground {
        if (loading) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        else {
            LazyColumn(contentPadding = PaddingValues(20.dp)) {
                item { Text("Events", color = Color.White, style = MaterialTheme.typography.headlineSmall); Spacer(Modifier.height(10.dp)) }
                itemsIndexed(events) { index, event ->
                    val eventKey = registrationKey(event)
                    val isReg = registeredIds.contains(eventKey)
                    val isRegistering = registeringIds.contains(eventKey)
                    EventExpandableCard(
                        event = event,
                        expanded = activeIndex == index,
                        showRegisterButton = true,
                        isRegistered = isReg,
                        isRegistering = isRegistering,
                        onToggle = { activeIndex = if (activeIndex == index) -1 else index },
                        onRegister = {
                            if (registeredIds.contains(eventKey)) {
                                toast(context, "Already registered for this event")
                                return@EventExpandableCard
                            }
                            if (registeringIds.contains(eventKey)) {
                                return@EventExpandableCard
                            }
                            registeringIds.add(eventKey)
                            scope.launch {
                                try {
                                    val res = ApiClient.registerEvent(mapOf("eventId" to event.eventId, "email" to student.email, "name" to student.name))
                                    if (res.optString("status") == "success") {
                                        if (!registeredIds.contains(eventKey)) {
                                            registeredIds.add(eventKey)
                                        }
                                        context.getSharedPreferences("events", Context.MODE_PRIVATE).edit {
                                            putString("reg_${student.email}", JSONArray(registeredIds).toString())
                                        }
                                        toast(context, "Registered!")
                                    } else {
                                        val message = res.optString("message", "Registration failed")
                                        if (message.contains("already", ignoreCase = true)) {
                                            if (!registeredIds.contains(eventKey)) {
                                                registeredIds.add(eventKey)
                                            }
                                            context.getSharedPreferences("events", Context.MODE_PRIVATE).edit {
                                                putString("reg_${student.email}", JSONArray(registeredIds).toString())
                                            }
                                        }
                                        toast(context, message)
                                    }
                                } catch (e: Exception) {
                                    val message = e.message ?: "Error"
                                    if (message.contains("already", ignoreCase = true)) {
                                        if (!registeredIds.contains(eventKey)) {
                                            registeredIds.add(eventKey)
                                        }
                                        context.getSharedPreferences("events", Context.MODE_PRIVATE).edit {
                                            putString("reg_${student.email}", JSONArray(registeredIds).toString())
                                        }
                                    }
                                    toast(context, message)
                                } finally {
                                    registeringIds.remove(eventKey)
                                }
                            }
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun StudentRegisteredScreen(student: StudentModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    val events = remember { mutableStateListOf<EventModel>() }

    fun fetch() {
        scope.launch {
            loading = true
            try {
                val fetched = ApiClient.getRegisteredEvents(student.email)
                events.clear(); events.addAll(fetched)
            } catch (e: Exception) { toast(context, "Error") }
            finally { loading = false }
        }
    }

    LaunchedEffect(Unit) { fetch() }

    GradientBackground {
        if (loading) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        else {
            LazyColumn(contentPadding = PaddingValues(20.dp)) {
                item { Text("My Events", color = Color.White, style = MaterialTheme.typography.headlineSmall); Spacer(Modifier.height(10.dp)) }
                itemsIndexed(events) { _, event ->
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0x14FFFFFF))) {
                        Column(Modifier.padding(16.dp)) {
                            Text(event.title, color = Color.White, fontWeight = FontWeight.Bold)
                            Text(event.deadline, color = Color.White.copy(0.7f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun EventExpandableCard(
    event: EventModel,
    expanded: Boolean,
    showRegisterButton: Boolean,
    isRegistered: Boolean = false,
    isRegistering: Boolean = false,
    onToggle: () -> Unit,
    onRegister: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onToggle() },
        colors = CardDefaults.cardColors(containerColor = if (expanded) Color(0x1FFFFFFF) else Color(0x14FFFFFF)),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(event.title, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (isRegistered) Icon(Icons.Default.CheckCircle, null, tint = Color.Green)
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                Text(event.longDesc, color = Color.White.copy(0.8f))
                Spacer(Modifier.height(10.dp))
                Text("Outcome: ${event.outcome}", color = Color.Cyan)
                Text("Deadline: ${event.deadline}", color = Color.Yellow)
                if (showRegisterButton) {
                    Spacer(Modifier.height(10.dp))
                    if (isRegistered) {
                        OutlinedButton(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Already Registered")
                        }
                    } else {
                        Button(onClick = onRegister, enabled = !isRegistering, modifier = Modifier.fillMaxWidth()) {
                            if (isRegistering) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                Spacer(Modifier.width(8.dp))
                                Text("Registering...")
                            } else {
                                Text("Register")
                            }
                        }
                    }
                }
            } else {
                Text(event.shortDesc, color = Color.White.copy(0.6f))
            }
        }
    }
}

@Composable
private fun GradientBackground(
    colors: List<Color> = listOf(Color(0xFF0F2027), Color(0xFF203A43)),
    content: @Composable () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colors)).padding(10.dp)) { content() }
}

@Composable
private fun CardContainer(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0x14FFFFFF)).padding(20.dp), content = content)
}

@Composable
private fun AppTextField(value: String, onValueChange: (String) -> Unit, label: String, isPassword: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun RoleSelector(selectedRole: String, onRoleChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Button(onClick = { onRoleChange("user") }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (selectedRole == "user") Color(0xFF3B82F6) else Color(0x14FFFFFF))) { Text("Student") }
        Spacer(Modifier.width(8.dp))
        Button(onClick = { onRoleChange("admin") }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (selectedRole == "admin") Color(0xFF3B82F6) else Color(0x14FFFFFF))) { Text("Admin") }
    }
}

private fun toast(context: Context, message: String) { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }

private fun normalizeRole(role: String): String {
    return when (role.trim().lowercase()) {
        "student", "user" -> "user"
        "admin" -> "admin"
        else -> role.trim().lowercase()
    }
}

private fun registrationKey(event: EventModel): String {
    return event.eventId
        .ifBlank { event.title }
        .trim()
        .lowercase()
}

private object ApiClient {
    private suspend fun request(
        action: String,
        method: String,
        params: Map<String, String> = emptyMap(),
        body: Map<String, String> = emptyMap()
    ): JSONObject {
        return withContext(Dispatchers.IO) {
            if (!isApiConfigured) throw IllegalStateException(API_NOT_CONFIGURED_MESSAGE)

            val urlStr = if (method == "GET") {
                "$BASE_URL?action=$action" + params.entries.joinToString("") {
                    "&${it.key}=${URLEncoder.encode(it.value, "UTF-8")}"
                }
            } else {
                BASE_URL
            }

            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 15000

            if (method == "POST") {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                val payload = JSONObject().put("type", action)
                body.forEach { payload.put(it.key, it.value) }
                OutputStreamWriter(conn.outputStream).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }
            }

            val responseCode = conn.responseCode
            val stream = if (responseCode in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.use { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()
            val trimmed = raw.trim()

            if (trimmed.startsWith("<!doctype html", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
                if (raw.contains(APPS_SCRIPT_NO_RETURN_TEXT)) {
                    throw IllegalStateException("Server error: endpoint returned no response. Please update Apps Script to always return output.")
                }
                throw IllegalStateException("Server error: invalid HTML response for action '$action'. Check Apps Script deployment.")
            }

            if (raw.contains(APPS_SCRIPT_NO_RETURN_TEXT)) {
                throw IllegalStateException("Server error: endpoint returned no response. Please update Apps Script to always return output.")
            }

            val parsed = parseJsonSafely(raw)

            if (responseCode !in 200..299) {
                throw IllegalStateException(parsed.optString("message", NETWORK_ERROR_MESSAGE))
            }

            parsed
        }
    }

    private fun parseJsonSafely(raw: String): JSONObject {
        if (raw.isBlank()) return JSONObject()
        return try {
            val trimmed = raw.trim()
            if (trimmed.startsWith("[")) JSONObject().put("data", JSONArray(trimmed)) else JSONObject(trimmed)
        } catch (_: Exception) {
            JSONObject().put("message", raw)
        }
    }

    private suspend fun requestWithFallback(actions: List<String>, params: Map<String, String> = emptyMap()): JSONObject {
        var lastError: Exception? = null
        for (action in actions) {
            try {
                val result = request(action, "GET", params = params)
                if (result.optString("status") == "error") {
                    lastError = IllegalStateException(result.optString("message", NETWORK_ERROR_MESSAGE))
                    continue
                }
                return result
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw (lastError ?: IllegalStateException(NETWORK_ERROR_MESSAGE))
    }

    private fun extractArray(result: JSONObject, keys: List<String>): JSONArray {
        for (key in keys) {
            val arr = result.optJSONArray(key)
            if (arr != null) return arr
        }
        return JSONArray()
    }

    suspend fun signupUser(p: Map<String, String>) = request("signup", "POST", body = p)
    suspend fun createEvent(p: Map<String, String>) = request("createEvent", "POST", body = p)
    suspend fun registerEvent(p: Map<String, String>) = request("registerEvent", "POST", body = p)

    suspend fun getUsers(): List<StudentModel> {
        val res = requestWithFallback(listOf("getUsers", "users"))
        val arr = extractArray(res, listOf("users", "data", "result"))
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            StudentModel(o.optString("userId"), o.optString("name"), o.optString("role"), o.optString("email"), o.optString("password"))
        }
    }

    suspend fun getEvents(): List<EventModel> {
        val res = requestWithFallback(listOf("getEvents", "events"))
        val arr = extractArray(res, listOf("events", "data", "result"))
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            EventModel(o.optString("eventId"), o.optString("title"), o.optString("shortDesc"), o.optString("longDesc"), o.optString("outcome"), o.optString("deadline"), o.optInt("registered"))
        }
    }

    suspend fun getRegisteredEvents(email: String): List<EventModel> {
        val res = request("registered", "GET", mapOf("email" to email))
        val arr = extractArray(res, listOf("events", "data", "result"))
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            EventModel(o.optString("eventId"), o.optString("title"), o.optString("shortDesc"), o.optString("longDesc"), o.optString("outcome"), o.optString("deadline"))
        }
    }
}
