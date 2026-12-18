package com.example.ui.dashboard

import android.content.Context
import android.media.ToneGenerator
import android.media.AudioManager
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.TransactionItem
import com.example.data.repository.OneClickRepository
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(onLogout: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { OneClickRepository(context) }
    val scope = rememberCoroutineScope()

    var transactions by remember { mutableStateOf<List<TransactionItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") } // All, Today, Pending, Verified, Bookings, Renewals

    var showAddDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var newAlertMessage by remember { mutableStateOf<String?>(null) }

    // Track previous count for real-time notification alert chime
    var previousCount by remember { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        repository.observeAllTransactions().collectLatest { list ->
            if (previousCount != -1 && list.size > previousCount) {
                // New transaction arrived! Trigger chime & vibration & toast
                try {
                    val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
                    tone.startTone(ToneGenerator.TONE_PROP_BEEP, 250)
                    val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                        vm.defaultVibrator
                    } else {
                        @Suppress("DEPRECATION")
                        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                    }
                    vibrator.vibrate(android.os.VibrationEffect.createOneShot(300, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                } catch (e: Exception) {
                    // Ignore audio/vibrate errors on emulators
                }
                val latest = list.firstOrNull()
                val alert = if (latest != null) {
                    "New Payment/Booking received: ₹${latest.amount} from ${latest.customerName}!"
                } else {
                    "New transaction received in real time!"
                }
                newAlertMessage = alert
                Toast.makeText(context, alert, Toast.LENGTH_LONG).show()
            }
            previousCount = list.size
            transactions = list
        }
    }

    // Calculations for summary cards
    val calendar = Calendar.getInstance()
    val todayDay = calendar.get(Calendar.DAY_OF_YEAR)
    val todayYear = calendar.get(Calendar.YEAR)
    val currentMonth = calendar.get(Calendar.MONTH)
    val currentYear = calendar.get(Calendar.YEAR)

    val todayTotal = transactions.filter {
        val cal = Calendar.getInstance().apply { time = it.timestamp.toDate() }
        it.isPaid && cal.get(Calendar.DAY_OF_YEAR) == todayDay && cal.get(Calendar.YEAR) == todayYear
    }.sumOf { it.amount }

    val monthTotal = transactions.filter {
        val cal = Calendar.getInstance().apply { time = it.timestamp.toDate() }
        it.isPaid && cal.get(Calendar.MONTH) == currentMonth && cal.get(Calendar.YEAR) == currentYear
    }.sumOf { it.amount }

    val pendingCount = transactions.count { !it.isPaid && !it.status.equals("Failed", ignoreCase = true) }
    val successfulCount = transactions.count { it.isPaid }

    // Filter & Search logic
    val filteredTransactions = transactions.filter { item ->
        val matchesSearch = searchQuery.isBlank() ||
                item.customerName.contains(searchQuery, ignoreCase = true) ||
                item.mobileNumber.contains(searchQuery, ignoreCase = true) ||
                item.utrId.contains(searchQuery, ignoreCase = true) ||
                item.userId.contains(searchQuery, ignoreCase = true)

        val matchesTab = when (selectedFilter) {
            "Today" -> {
                val cal = Calendar.getInstance().apply { time = item.timestamp.toDate() }
                cal.get(Calendar.DAY_OF_YEAR) == todayDay && cal.get(Calendar.YEAR) == todayYear
            }
            "Pending" -> !item.isPaid
            "Verified" -> item.isPaid
            "Bookings" -> item.isBooking
            "Renewals" -> item.isRenewal
            else -> true
        }

        matchesSearch && matchesTab
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_oneclick_logo),
                            contentDescription = "Logo",
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("OneClickInternet Sync", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("OneClick Internet Broadband Services • Real-Time Payment & UTR Sync", fontSize = 10.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                actions = {
                    IconButton(onClick = { showExportDialog = true }) {
                        Icon(Icons.Default.Download, contentDescription = "Export CSV")
                    }
                    IconButton(onClick = onLogout) {
                        Icon(Icons.Default.Logout, contentDescription = "Logout")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Record Payment", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Real-time alert banner if present
            if (newAlertMessage != null) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = newAlertMessage!!,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1.0f),
                                fontWeight = FontWeight.Medium
                            )
                            IconButton(onClick = { newAlertMessage = null }) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            }
                        }
                    }
                }
            }

            // Summary Cards Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SummaryCard(
                            title = "Today Collection",
                            value = "₹${String.format("%,.0f", todayTotal)}",
                            icon = Icons.Default.Today,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryCard(
                            title = "This Month",
                            value = "₹${String.format("%,.0f", monthTotal)}",
                            icon = Icons.Default.DateRange,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SummaryCard(
                            title = "Pending UTR Count",
                            value = "$pendingCount",
                            icon = Icons.Default.PendingActions,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryCard(
                            title = "Verified Count",
                            value = "$successfulCount",
                            icon = Icons.Default.CheckCircle,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search by Customer Name, Mobile, or UTR ID...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
            }

            // Filter Tabs
            item {
                val tabs = listOf("All", "Today", "Pending", "Verified", "Bookings", "Renewals")
                ScrollableTabRow(
                    selectedTabIndex = tabs.indexOf(selectedFilter).coerceAtLeast(0),
                    edgePadding = 0.dp,
                    containerColor = Color.Transparent,
                    divider = {}
                ) {
                    tabs.forEach { tab ->
                        Tab(
                            selected = selectedFilter == tab,
                            onClick = { selectedFilter = tab },
                            text = { Text(tab, fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }
            }

            // Transaction Header Count
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Unified Real-Time Payment & UTR Feed (${filteredTransactions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "(default) DB Sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Transaction List
            if (filteredTransactions.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No transactions found", color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            } else {
                items(filteredTransactions, key = { it.id.ifEmpty { it.hashCode().toString() } }) { item ->
                    TransactionCard(
                        item = item,
                        onVerify = {
                            scope.launch {
                                repository.updateTransactionStatus(item, "Paid")
                                Toast.makeText(context, "Verified UTR & Marked Paid across collections!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddPaymentDialog(
            onDismiss = { showAddDialog = false },
            onSave = { newItem ->
                scope.launch {
                    repository.addTransaction(newItem)
                    showAddDialog = false
                    Toast.makeText(context, "Payment/UTR recorded to (default) DB!", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showExportDialog) {
        ExportCsvDialog(
            transactions = transactions,
            onDismiss = { showExportDialog = false }
        )
    }
}

@Composable
fun SummaryCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = color)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = contentColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun TransactionCard(item: TransactionItem, onVerify: () -> Unit) {
    val dateFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
    val dateStr = try {
        dateFormat.format(item.timestamp.toDate())
    } catch (e: Exception) {
        "Just now"
    }

    val isPaid = item.isPaid
    val statusColor = if (isPaid) Color(0xFF2E7D32) else Color(0xFFEF6C00)
    val statusBg = if (isPaid) Color(0xFFE8F5E9) else Color(0xFFFFF3E0)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (item.isBooking) Icons.Default.PersonAdd else Icons.Default.Wifi,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.customerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    color = statusBg,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = item.status.uppercase(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Mobile: ${item.mobileNumber}", style = MaterialTheme.typography.bodyMedium)
                    Text("User ID: ${item.userId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    Text("Plan/Service: ${item.planType}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "₹${item.amount}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${item.paymentMethod} • ${item.utrId.ifEmpty { "Cash/Manual" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )

                if (!isPaid) {
                    Button(
                        onClick = onVerify,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Verify UTR & Mark Paid", fontSize = 12.sp)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Verified & Synced", style = MaterialTheme.typography.bodySmall, color = Color(0xFF2E7D32), fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPaymentDialog(onDismiss: () -> Unit, onSave: (TransactionItem) -> Unit) {
    var customerName by remember { mutableStateOf("") }
    var mobileNumber by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }
    var planType by remember { mutableStateOf("50 Mbps - 30 Days") }
    var amount by remember { mutableStateOf("499") }
    var paymentMethod by remember { mutableStateOf("PhonePe") }
    var utrId by remember { mutableStateOf("") }
    var collection by remember { mutableStateOf("payments") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Payment / UTR", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Customer Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = mobileNumber,
                    onValueChange = { mobileNumber = it },
                    label = { Text("Mobile Number") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it },
                    label = { Text("User ID (e.g. OC-12345)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = planType,
                    onValueChange = { planType = it },
                    label = { Text("Plan / Service Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (₹)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = utrId,
                    onValueChange = { utrId = it },
                    label = { Text("UTR / Transaction Reference ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = collection == "payments",
                        onClick = { collection = "payments" },
                        label = { Text("Payment") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = collection == "bookings",
                        onClick = { collection = "bookings"; planType = "₹300 New Connection"; amount = "300" },
                        label = { Text("Booking") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = collection == "renewals",
                        onClick = { collection = "renewals" },
                        label = { Text("Renewal") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (customerName.isNotBlank() && mobileNumber.isNotBlank()) {
                        val item = TransactionItem(
                            collection = collection,
                            customerName = customerName,
                            mobileNumber = mobileNumber,
                            userId = userId.ifEmpty { "OC-${(10000..99999).random()}" },
                            planType = planType,
                            amount = amount.toDoubleOrNull() ?: 499.0,
                            paymentMethod = paymentMethod,
                            utrId = utrId.ifEmpty { "UTR-${System.currentTimeMillis()}" },
                            timestamp = Timestamp.now(),
                            status = "Paid",
                            operatorId = "oneclicknet"
                        )
                        onSave(item)
                    }
                }
            ) {
                Text("Record & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ExportCsvDialog(transactions: List<TransactionItem>, onDismiss: () -> Unit) {
    val csvContent = remember {
        buildString {
            appendLine("ID,Collection,Customer Name,Mobile,User ID,Plan Type,Amount,Payment Method,UTR ID,Status,Date")
            val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            transactions.forEach { t ->
                val dateStr = try { dateFormat.format(t.timestamp.toDate()) } catch (e: Exception) { "" }
                appendLine("${t.id},${t.collection},\"${t.customerName}\",${t.mobileNumber},${t.userId},\"${t.planType}\",${t.amount},${t.paymentMethod},${t.utrId},${t.status},$dateStr")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export CSV / Excel Report", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Generated CSV records for accounting (${transactions.size} records):", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = csvContent,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    textStyle = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
