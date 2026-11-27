package com.example.cobranza

import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.cobranza.ui.theme.CobranzaTheme
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    private val viewModel: LoanViewModel by viewModels()
    private val boliviaZone = TimeZone.getTimeZone("America/La_Paz")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        createNotificationChannel()
        scheduleDailyReminder()
        setContent {
            CobranzaTheme {
                var user by remember { mutableStateOf(FirebaseAuth.getInstance().currentUser) }
                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth -> user = auth.currentUser }
                    FirebaseAuth.getInstance().addAuthStateListener(listener)
                    onDispose { FirebaseAuth.getInstance().removeAuthStateListener(listener) }
                }
                if (user == null) LoginScreen() else CobranzaApp(viewModel)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Recordatorios de Cobranza"
            val channel = NotificationChannel("COBRANZA_REMINDER", name, NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Canal para avisos de cobros diarios"
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun scheduleDailyReminder() {
        val alarmManager = getSystemService(AlarmManager::class.java)
        val intent = Intent(this, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val calendar = Calendar.getInstance(boliviaZone).apply {
            timeInMillis = System.currentTimeMillis()
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }
        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager?.canScheduleExactAlarms() == true) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
            } else {
                alarmManager?.setInexactRepeating(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, AlarmManager.INTERVAL_DAY, pendingIntent)
            }
        } else {
            alarmManager?.setInexactRepeating(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, AlarmManager.INTERVAL_DAY, pendingIntent)
        }
    }
}

@Composable
fun LoginScreen() {
    val context = LocalContext.current
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isSignUp by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = if (isSignUp) "Registrar Cobrador" else "Control de Cobranza", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))
        TextField(value = email, onValueChange = { email = it }, label = { Text("Correo") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(modifier = Modifier.height(8.dp))
        TextField(value = password, onValueChange = { password = it }, label = { Text("Contraseña") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = {
            if (email.isNotBlank() && password.isNotBlank()) {
                val auth = FirebaseAuth.getInstance()
                if (isSignUp) auth.createUserWithEmailAndPassword(email.trim(), password.trim()).addOnFailureListener { Toast.makeText(context, "Error: ${it.message}", Toast.LENGTH_LONG).show() }
                else auth.signInWithEmailAndPassword(email.trim(), password.trim()).addOnFailureListener { Toast.makeText(context, "Error: ${it.message}", Toast.LENGTH_LONG).show() }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (isSignUp) "Registrar" else "Entrar") }
        TextButton(onClick = { isSignUp = !isSignUp }) { Text(if (isSignUp) "¿Ya tienes cuenta? Entrar" else "¿Nuevo cobrador? Regístrate") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CobranzaApp(viewModel: LoanViewModel) {
    val context = LocalContext.current
    val boliviaZone = TimeZone.getTimeZone("America/La_Paz")
    var mainTabSelected by remember { mutableIntStateOf(0) }
    var selectedLoanId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val allLoans by viewModel.loans.collectAsState()
    val selectedLoanDetail = allLoans.find { it.id == selectedLoanId }

    val loans by viewModel.filteredLoans.collectAsState()
    val allLogs by viewModel.logs.collectAsState()
    val historyLogs by viewModel.historyLogs.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val dailyGoal by viewModel.dailyGoal.collectAsState()
    val collectedToday by viewModel.collectedToday.collectAsState()
    val totalDebt by viewModel.totalDebt.collectAsState()
    val historySummary by viewModel.historySummary.collectAsState()
    val historyDate by viewModel.historyDate.collectAsState()
    val showFinished by viewModel.showFinished.collectAsState()
    val selectedFreq by viewModel.selectedFrequency.collectAsState()

    if (selectedLoanDetail != null) {
        LoanDetailScreen(
            loan = selectedLoanDetail,
            viewModel = viewModel,
            onBack = { selectedLoanId = null }
        )
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (showFinished) "Pagados" else "Cobranza") },
                    actions = {
                        if (mainTabSelected == 1) {
                            IconButton(onClick = {
                                val detail = historyLogs.joinToString("\n") { log ->
                                    val amountStr = String.format(Locale.US, "%.2f", log.amount)
                                    "🔹 ${log.loanName}: ${log.action} *\$${amountStr}*"
                                }
                                val report = "📊 *REPORTE DE COBRANZA*\n📅 Fecha: $historyDate\n----------------------------\n$historySummary\n----------------------------\n✅ *DETALLE:*\n$detail"
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, report)
                                }
                                context.startActivity(Intent.createChooser(intent, "Compartir Reporte"))
                            }) { Icon(Icons.Default.Share, "Reporte", tint = MaterialTheme.colorScheme.primary) }
                        }
                        IconButton(onClick = { viewModel.toggleShowFinished() }) {
                            Icon(imageVector = if (showFinished) Icons.Default.History else Icons.Default.CheckCircle, contentDescription = null, tint = if (showFinished) Color(0xFF4CAF50) else LocalContentColor.current)
                        }
                        IconButton(onClick = { viewModel.signOut() }) { Icon(Icons.AutoMirrored.Filled.ExitToApp, null) }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = mainTabSelected == 0, onClick = { mainTabSelected = 0 }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Cobros") })
                    NavigationBarItem(selected = mainTabSelected == 1, onClick = { mainTabSelected = 1 }, icon = { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text("Historial") })
                }
            },
            floatingActionButton = {
                if (mainTabSelected == 0 && !showFinished) {
                    FloatingActionButton(onClick = { showAddDialog = true }) { Icon(Icons.Default.Add, null) }
                }
            }
        ) { innerPadding ->
            Column(modifier = Modifier.padding(innerPadding)) {
                if (mainTabSelected == 0) {
                    Card(modifier = Modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("Meta de Hoy", style = MaterialTheme.typography.labelSmall)
                                    Text("\$${String.format(Locale.US, "%.2f", dailyGoal)}", fontWeight = FontWeight.Bold)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Recaudado", style = MaterialTheme.typography.labelSmall)
                                    Text("\$${String.format(Locale.US, "%.2f", collectedToday)}", color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { if (dailyGoal > 0) (collectedToday / dailyGoal).toFloat().coerceIn(0f, 1f) else 0f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Text("Deuda Total: \$${String.format(Locale.US, "%.2f", totalDebt)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    TextField(value = searchQuery, onValueChange = { viewModel.onSearchQueryChange(it) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Buscar cliente...") }, leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(12.dp), colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))

                    val freqOptions = listOf(
                        "Todos" to Frequency.ALL,
                        "Diario" to Frequency.DAILY,
                        "Semanal" to Frequency.WEEKLY,
                        "Mensual" to Frequency.MONTHLY
                    )
                    LazyRow(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(freqOptions) { (name, freq) ->
                            FilterChip(selected = selectedFreq == freq, onClick = { viewModel.onFrequencyChange(freq) }, label = { Text(name) })
                        }
                    }

                    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(loans) { loan ->
                            LoanItem(
                                loan = loan,
                                onShare = {
                                    val loanLogs = allLogs.filter { it.loanId == loan.id }.sortedBy { it.timestamp }
                                    val report = StringBuilder("📊 *HISTORIAL DE CLIENTE*\n👤 *Nombre:* ${loan.name}\n💰 *Total:* $${String.format(Locale.US, "%.2f", loan.totalAmount)}\n📉 *Pendiente:* $${String.format(Locale.US, "%.2f", loan.remainingAmount)}\n----------------------------\n")
                                    if (loanLogs.isEmpty()) {
                                        report.append("Sin movimientos registrados.")
                                    } else {
                                        loanLogs.forEach { log ->
                                            val dateStr = log.targetDate.ifEmpty { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).apply { timeZone = boliviaZone }.format(Date(log.timestamp)) }
                                            report.append("🔹 $dateStr - ${log.action}")
                                            if (log.amount > 0) report.append(": $${String.format(Locale.US, "%.2f", log.amount)}")
                                            report.append("\n")
                                        }
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, report.toString())
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Compartir Historial"))
                                },
                                onClick = { selectedLoanId = loan.id }
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Historial: $historyDate", fontWeight = FontWeight.Bold)
                                    Text(historySummary, style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = {
                                    val cal = Calendar.getInstance(boliviaZone)
                                    DatePickerDialog(context, { _, y, m, d ->
                                        val newDate = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                                        viewModel.onHistoryDateChange(newDate)
                                    }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
                                }) { Icon(Icons.Default.DateRange, null) }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(historyLogs) { log -> LogItem(log) }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddLoanDialog(onDismiss = { showAddDialog = false }, onAdd = { name, phone, address, principal, interest, total, freqStr, lateFee, startDate, endDate, installments, photo, idCard ->
            val freqEnum = when(freqStr) {
                "Diario" -> Frequency.DAILY
                "Semanal" -> Frequency.WEEKLY
                "Mensual" -> Frequency.MONTHLY
                else -> Frequency.DAILY
            }
            viewModel.addLoan(context.contentResolver, name, phone, address, principal, interest, total, installments, lateFee, startDate, endDate, freqEnum, photo, idCard) { success ->
                if (success) showAddDialog = false
            }
        })
    }
}

@Composable
fun LoanItem(loan: Loan, onShare: () -> Unit, onClick: () -> Unit) {
    val boliviaZone = TimeZone.getTimeZone("America/La_Paz")
    val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).apply { timeZone = boliviaZone }.format(Date())
    val todayStatus = loan.statusPerDay[todayKey]
    val isAttended = todayStatus != null

    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.alpha(if (isAttended) 0.6f else 1f), 
        elevation = CardDefaults.cardElevation(defaultElevation = if (isAttended) 0.dp else 2.dp),
        colors = CardDefaults.cardColors(containerColor = if (isAttended) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(50.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                if (loan.photoUrl.isNotEmpty()) {
                    AsyncImage(model = loan.photoUrl, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Text(loan.name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 20.sp)
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = loan.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(text = "Total: \$${String.format(Locale.US, "%.2f", loan.totalAmount)}", fontSize = 13.sp, color = Color.Gray)
                Text(text = "Cuota: \$${String.format(Locale.US, "%.2f", loan.paymentAmount)}", fontSize = 13.sp, color = Color.Gray)
                Text(text = "Pendiente: \$${String.format(Locale.US, "%.2f", loan.remainingAmount)}", color = if (isAttended) Color.Gray else MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Default.Share, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
            }
            when (todayStatus) {
                "PAID" -> Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF4CAF50))
                "MISSED" -> Icon(Icons.Default.Close, null, tint = Color(0xFFC62828))
                else -> Icon(Icons.Default.ChevronRight, null, tint = Color.Gray)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanDetailScreen(loan: Loan, viewModel: LoanViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val boliviaZone = TimeZone.getTimeZone("America/La_Paz")
    val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).apply { timeZone = boliviaZone }.format(Date())
    var showAbonoDialog by remember { mutableStateOf(false) }
    var abonoAmount by remember { mutableStateOf("") }
    var showEditDialog by remember { mutableStateOf(false) }

    val allLogs by viewModel.logs.collectAsState()
    val loanLogs = allLogs.filter { it.loanId == loan.id }.sortedByDescending { it.timestamp }

    val missingDates = remember(loan) {
        val missing = mutableListOf<String>()
        val cal = Calendar.getInstance(boliviaZone)
        val todayCal = Calendar.getInstance(boliviaZone)
        todayCal.set(Calendar.HOUR_OF_DAY, 0); todayCal.set(Calendar.MINUTE, 0); todayCal.set(Calendar.SECOND, 0); todayCal.set(Calendar.MILLISECOND, 0)
        
        cal.timeInMillis = loan.startDate
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).apply { timeZone = boliviaZone }
        
        while (cal.timeInMillis < todayCal.timeInMillis) {
            val dateKey = sdf.format(cal.time)
            if (!loan.statusPerDay.containsKey(dateKey)) {
                missing.add(dateKey)
            }
            when (loan.frequency) {
                Frequency.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
                Frequency.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                Frequency.MONTHLY -> cal.add(Calendar.MONTH, 1)
                else -> cal.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        missing.reversed()
    }
    var showMissingDatesDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(loan.name) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = {
                    IconButton(onClick = { showEditDialog = true }) { Icon(Icons.Default.Edit, null) }
                    IconButton(onClick = { viewModel.deleteLoan(loan); onBack() }) { Icon(Icons.Default.Delete, null) }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(modifier = Modifier.padding(innerPadding).fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                Box(modifier = Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                    if (loan.photoUrl.isNotEmpty()) {
                        AsyncImage(model = loan.photoUrl, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Text(loan.name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 48.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(loan.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(loan.phone, color = Color.Gray)
                Text(loan.address, color = Color.Gray)
                
                Spacer(Modifier.height(24.dp))
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Interés", style = MaterialTheme.typography.labelSmall)
                        Text("${loan.interestRate}%", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Pendiente", style = MaterialTheme.typography.labelSmall)
                        Text("\$${String.format(Locale.US, "%.2f", loan.remainingAmount)}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Cuota", style = MaterialTheme.typography.labelSmall)
                        Text("\$${String.format(Locale.US, "%.2f", loan.paymentAmount)}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
                
                Spacer(Modifier.height(24.dp))
                
                val todayStatus = loan.statusPerDay[todayKey]
                val isPaid = todayStatus == "PAID"
                val isMissed = todayStatus == "MISSED"
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.markDateStatus(loan, todayKey, PaymentStatus.PAID) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (isPaid) Color(0xFF2E7D32) else Color(0xFF2E7D32).copy(alpha = 0.3f))) {
                        if (isPaid) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp).padding(end = 4.dp))
                        Text(if (isPaid) "PAGADO" else "PAGO")
                    }
                    Button(onClick = { viewModel.markDateStatus(loan, todayKey, PaymentStatus.MISSED) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (isMissed) Color(0xFFC62828) else Color(0xFFC62828).copy(alpha = 0.3f))) {
                        if (isMissed) Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp).padding(end = 4.dp))
                        Text(if (isMissed) "ATRASADO" else "ATRASO")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showAbonoDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("ABONO EXTRA")
                }
                
                if (missingDates.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { showMissingDatesDialog = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE65100))) {
                        Text("DÍAS SIN REGISTRAR (${missingDates.size})")
                    }
                }
                
                if (loan.idCardPhotoUrl.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text("Carnet de Identidad", fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
                    AsyncImage(model = loan.idCardPhotoUrl, contentDescription = "CI", modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Fit)
                }
                
                Spacer(Modifier.height(32.dp))
                Text("Historial del Cliente", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
            }
            
            items(loanLogs) { log ->
                ClientLogItem(log = log, onUndo = { viewModel.undoLog(loan, log) })
            }
            
            item {
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showAbonoDialog) {
        AlertDialog(
            onDismissRequest = { showAbonoDialog = false },
            title = { Text("Registrar Abono") },
            text = { TextField(value = abonoAmount, onValueChange = { abonoAmount = it }, label = { Text("Monto") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { TextButton(onClick = { val amt = abonoAmount.toDoubleOrNull() ?: 0.0; if (amt > 0) viewModel.addAbono(loan, amt); showAbonoDialog = false }) { Text("Registrar") } },
            dismissButton = { TextButton(onClick = { showAbonoDialog = false }) { Text("Cancelar") } }
        )
    }
    
    if (showEditDialog) {
        EditLoanDialog(loan = loan, onDismiss = { showEditDialog = false }, onUpdate = { n, p, a, ph, id ->
            viewModel.updateLoanDetails(context.contentResolver, loan, n, p, a, ph, id)
            showEditDialog = false
        })
    }

    if (showMissingDatesDialog) {
        AlertDialog(
            onDismissRequest = { showMissingDatesDialog = false },
            title = { Text("Días sin registrar") },
            text = {
                LazyColumn {
                    items(missingDates) { dateKey ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(dateKey, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Button(onClick = { viewModel.markDateStatus(loan, dateKey, PaymentStatus.PAID) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("PAGO", fontSize = 12.sp) }
                                Button(onClick = { viewModel.markDateStatus(loan, dateKey, PaymentStatus.MISSED) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("ATRASO", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMissingDatesDialog = false }) { Text("Cerrar") } }
        )
    }
}

@Composable
fun ClientLogItem(log: LoanLog, onUndo: () -> Unit) {
    val boliviaZone = TimeZone.getTimeZone("America/La_Paz")
    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).apply { timeZone = boliviaZone }
    val (icon, color) = when {
        log.action.contains("PAGO") -> Icons.Default.CheckCircle to Color(0xFF2E7D32)
        log.action.contains("ABONO") -> Icons.Default.AddCircle to Color(0xFF1976D2)
        log.action.contains("ATRASO") -> Icons.Default.Close to Color(0xFFC62828)
        else -> Icons.Default.Info to Color.Gray
    }
    var showConfirmUndo by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Column { 
                    Text(log.action, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    val dateStr = if (log.action.contains("FECHA")) "Cuota: ${log.targetDate} • " else ""
                    Text("$dateStr${sdf.format(Date(log.timestamp))}", fontSize = 12.sp, color = Color.Gray) 
                }
            }
            if (log.action != "CREACIÓN" && log.action != "DATOS EDITADOS" && log.action != "ELIMINADO") {
                Column(horizontalAlignment = Alignment.End) {
                    Text("\$${String.format(Locale.US, "%.2f", log.amount)}", color = color, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showConfirmUndo = true }, contentPadding = PaddingValues(0.dp), modifier = Modifier.height(24.dp)) {
                        Text("Deshacer", fontSize = 12.sp, color = Color.Red)
                    }
                }
            }
        }
    }

    if (showConfirmUndo) {
        AlertDialog(
            onDismissRequest = { showConfirmUndo = false },
            title = { Text("Deshacer movimiento") },
            text = { Text("¿Estás seguro de deshacer este movimiento (${log.action})?") },
            confirmButton = {
                TextButton(onClick = { 
                    onUndo()
                    showConfirmUndo = false 
                }) { Text("Sí, Deshacer", color = Color.Red) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmUndo = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
fun AddLoanDialog(onDismiss: () -> Unit, onAdd: (String, String, String, Double, Double, Double, String, Double, Long, Long, Int, Uri?, Uri?) -> Unit) {
    val context = LocalContext.current
    val boliviaZone = TimeZone.getTimeZone("America/La_Paz")
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var principal by remember { mutableStateOf("") }
    var interest by remember { mutableStateOf("0") }
    var lateFee by remember { mutableStateOf("10.0") }
    var frequency by remember { mutableStateOf("Diario") }
    
    val currentCal = Calendar.getInstance(boliviaZone).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    var startDate by remember { mutableStateOf(currentCal.timeInMillis) }
    
    val endCal = Calendar.getInstance(boliviaZone).apply { 
        timeInMillis = currentCal.timeInMillis
        add(Calendar.MONTH, 1) 
    }
    var endDate by remember { mutableStateOf(endCal.timeInMillis) }
    
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var idCardUri by remember { mutableStateOf<Uri?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { photoUri = it }
    val idCardLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { idCardUri = it }

    val principalVal = principal.toDoubleOrNull() ?: 0.0
    val interestVal = interest.toDoubleOrNull() ?: 0.0
    val totalAmount = principalVal + (principalVal * (interestVal / 100))

    var installments = 0
    if (endDate > startDate) {
        val sCal = Calendar.getInstance(boliviaZone).apply { timeInMillis = startDate }
        val eCal = Calendar.getInstance(boliviaZone).apply { timeInMillis = endDate }
        while (sCal.timeInMillis < eCal.timeInMillis) {
            when (frequency) {
                "Diario" -> sCal.add(Calendar.DAY_OF_YEAR, 1)
                "Semanal" -> sCal.add(Calendar.WEEK_OF_YEAR, 1)
                "Mensual" -> sCal.add(Calendar.MONTH, 1)
                else -> sCal.add(Calendar.DAY_OF_YEAR, 1)
            }
            installments++
        }
    }
    val paymentAmount = if (installments > 0) totalAmount / installments else totalAmount

    AlertDialog(
        onDismissRequest = { if(!isSaving) onDismiss() },
        confirmButton = {
            Button(onClick = {
                val fee = lateFee.toDoubleOrNull() ?: 0.0
                if (name.isNotBlank() && principalVal > 0 && installments > 0) {
                    isSaving = true
                    onAdd(name, phone, address, principalVal, interestVal, totalAmount, frequency, fee, startDate, endDate, installments, photoUri, idCardUri)
                }
            }, enabled = !isSaving) { Text("Agregar") }
        },
        dismissButton = {
            if(!isSaving) {
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
        title = { Text("Nuevo Préstamo") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth(), enabled = !isSaving)
                TextField(value = phone, onValueChange = { phone = it }, label = { Text("Celular") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(), enabled = !isSaving)
                TextField(value = address, onValueChange = { address = it }, label = { Text("Dirección") }, modifier = Modifier.fillMaxWidth(), enabled = !isSaving)
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(value = principal, onValueChange = { principal = it }, label = { Text("Monto Base") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f), enabled = !isSaving)
                    TextField(value = interest, onValueChange = { interest = it }, label = { Text("Interés %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f), enabled = !isSaving)
                }
                
                Text("Total a pagar: \$${String.format(Locale.US, "%.2f", totalAmount)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                
                TextField(value = lateFee, onValueChange = { lateFee = it }, label = { Text("Multa por Atraso") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), enabled = !isSaving)
                
                OutlinedButton(onClick = { 
                    val cal = Calendar.getInstance(boliviaZone).apply { timeInMillis = startDate }
                    DatePickerDialog(context, { _, y, m, d ->
                        val newCal = Calendar.getInstance(boliviaZone)
                        newCal.set(y, m, d, 0, 0, 0)
                        startDate = newCal.timeInMillis
                        if (endDate <= startDate) {
                            val nextCal = Calendar.getInstance(boliviaZone).apply { 
                                timeInMillis = startDate
                                add(Calendar.MONTH, 1) 
                            }
                            endDate = nextCal.timeInMillis
                        }
                    }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
                }, modifier = Modifier.fillMaxWidth(), enabled = !isSaving) {
                    val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).apply { timeZone = boliviaZone }
                    Text("Inicia: ${sdf.format(Date(startDate))}")
                }
                
                OutlinedButton(onClick = { 
                    val cal = Calendar.getInstance(boliviaZone).apply { timeInMillis = endDate }
                    val datePickerDialog = DatePickerDialog(context, { _, y, m, d ->
                        val newCal = Calendar.getInstance(boliviaZone)
                        newCal.set(y, m, d, 0, 0, 0)
                        endDate = newCal.timeInMillis
                    }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
                    datePickerDialog.datePicker.minDate = startDate
                    datePickerDialog.show()
                }, modifier = Modifier.fillMaxWidth(), enabled = !isSaving) {
                    val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).apply { timeZone = boliviaZone }
                    Text("Termina: ${sdf.format(Date(endDate))}")
                }
                
                Text("Cuotas: $installments", style = MaterialTheme.typography.bodySmall)
                Text("Pago por cuota: \$${String.format(Locale.US, "%.2f", paymentAmount)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                
                Text("Frecuencia", style = MaterialTheme.typography.labelSmall)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Diario", "Semanal", "Mensual").forEach { freq ->
                        FilterChip(selected = frequency == freq, onClick = { frequency = freq }, label = { Text(freq) }, enabled = !isSaving)
                    }
                }
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { photoLauncher.launch("image/*") }, modifier = Modifier.weight(1f), enabled = !isSaving) { Text("Foto") }
                    Button(onClick = { idCardLauncher.launch("image/*") }, modifier = Modifier.weight(1f), enabled = !isSaving) { Text("Carnet") }
                }
                if(isSaving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    )
}

@Composable
fun EditLoanDialog(loan: Loan, onDismiss: () -> Unit, onUpdate: (String, String, String, Uri?, Uri?) -> Unit) {
    var name by remember { mutableStateOf(loan.name) }
    var phone by remember { mutableStateOf(loan.phone) }
    var address by remember { mutableStateOf(loan.address) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var idCardUri by remember { mutableStateOf<Uri?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { photoUri = it }
    val idCardLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { idCardUri = it }

    AlertDialog(onDismissRequest = { if(!isSaving) onDismiss() },
        confirmButton = { TextButton(onClick = { isSaving = true; onUpdate(name, phone, address, photoUri, idCardUri) }, enabled = !isSaving) { Text("Guardar") } },
        dismissButton = {
            if(!isSaving) {
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
        title = { Text("Editar Datos") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onClick = { photoLauncher.launch("image/*") }, modifier = Modifier.weight(1f), enabled = !isSaving) { Text("Foto") }; Button(onClick = { idCardLauncher.launch("image/*") }, modifier = Modifier.weight(1f), enabled = !isSaving) { Text("Carnet") } }
            TextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, enabled = !isSaving, modifier = Modifier.fillMaxWidth())
            TextField(value = phone, onValueChange = { phone = it }, label = { Text("Celular") }, enabled = !isSaving, modifier = Modifier.fillMaxWidth())
            TextField(value = address, onValueChange = { address = it }, label = { Text("Dirección") }, enabled = !isSaving, modifier = Modifier.fillMaxWidth())
            if(isSaving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } }
    )
}

@Composable
fun LogItem(log: LoanLog) {
    val context = LocalContext.current
    val boliviaZone = TimeZone.getTimeZone("America/La_Paz")
    val timeSdf = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = boliviaZone }
    val (icon, color) = when {
        log.action.contains("PAGO") -> Icons.Default.CheckCircle to Color(0xFF2E7D32)
        log.action.contains("ABONO") -> Icons.Default.AddCircle to Color(0xFF1976D2)
        else -> Icons.Default.Info to Color.Gray
    }

    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = color.copy(alpha = 0.7f), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Column { Text(log.loanName, fontWeight = FontWeight.Bold, fontSize = 15.sp); Text(log.action + " • " + timeSdf.format(Date(log.timestamp)), fontSize = 12.sp, color = Color.Gray) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (log.amount != 0.0) Text("\$${String.format(Locale.US, "%.2f", log.amount)}", color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if(log.action.contains("PAGO") || log.action.contains("ABONO")) {
                    IconButton(onClick = {
                        val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).apply { timeZone = boliviaZone }
                        val amountStr = String.format(Locale.US, "%.2f", log.amount)
                        val dateStr = log.targetDate.ifEmpty { sdf.format(Date(log.timestamp)) }
                        val shareMsg = "✅ *RECIBO DE PAGO*\n👤 *Cliente:* " + log.loanName + "\n📝 *Concepto:* " + log.action + "\n💰 *Monto:* \$" + amountStr + "\n📅 *Fecha:* " + dateStr + "\n⏰ *Hora:* " + timeSdf.format(Date(log.timestamp)) + "\n¡Gracias por su puntualidad!"
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, shareMsg) }, "Enviar Recibo"))
                    }) { Icon(Icons.Default.Share, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) }
                }
            }
        }
    }
}
