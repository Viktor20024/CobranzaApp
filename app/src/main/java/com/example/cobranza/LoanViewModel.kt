package com.example.cobranza

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

class LoanViewModel : ViewModel() {
    private val firestoreManager = FirestoreManager()
    private val storageManager = StorageManager()
    private val auth = FirebaseAuth.getInstance()
    private val boliviaZone = TimeZone.getTimeZone("America/La_Paz")

    private val _loans = MutableStateFlow<List<Loan>>(emptyList())
    val loans: StateFlow<List<Loan>> = _loans

    private val _logs = MutableStateFlow<List<LoanLog>>(emptyList())
    val logs: StateFlow<List<LoanLog>> = _logs

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _showFinished = MutableStateFlow(false)
    val showFinished: StateFlow<Boolean> = _showFinished

    private val _selectedFrequency = MutableStateFlow(Frequency.ALL)
    val selectedFrequency: StateFlow<Frequency> = _selectedFrequency

    private val _historyDate = MutableStateFlow(getTodayKey())
    val historyDate: StateFlow<String> = _historyDate

    private fun getTodayKey(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        sdf.timeZone = boliviaZone
        return sdf.format(Date())
    }

    val filteredLoans: StateFlow<List<Loan>> = combine(
        _loans, _searchQuery, _showFinished, _selectedFrequency
    ) { loans, query, finished, freq ->
        val cal = Calendar.getInstance(boliviaZone)
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val todayStart = cal.timeInMillis
        val todayKey = getTodayKey()
        
        loans.filter { loan ->
            val matchesQuery = loan.name.contains(query, ignoreCase = true)
            val isFinished = loan.remainingAmount <= 0
            val matchesFreq = freq == Frequency.ALL || loan.frequency == freq
            if (finished) matchesQuery && isFinished else matchesQuery && !isFinished && matchesFreq
        }.sortedWith(compareBy<Loan> { loan ->
            val hasStarted = loan.startDate <= todayStart
            val status = loan.statusPerDay[todayKey] ?: "PENDING"
            if (!hasStarted) 3
            else when (status) {
                "PENDING" -> 0
                "MISSED" -> 1
                "PAID" -> 2
                else -> 4
            }
        }.thenBy { it.name })
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val dailyGoal: StateFlow<Double> = combine(_loans, _selectedFrequency) { loans, freq ->
        val cal = Calendar.getInstance(boliviaZone)
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val todayKey = getTodayKey()
        loans.filter { 
            it.remainingAmount > 0 && 
            (freq == Frequency.ALL || it.frequency == freq) && 
            it.startDate <= cal.timeInMillis &&
            it.statusPerDay[todayKey] != "MISSED"
        }.sumOf { it.paymentAmount }
    }.stateIn(viewModelScope, SharingStarted.Lazily, 0.0)

    val collectedToday: StateFlow<Double> = _logs.map { list ->
        val today = getTodayKey()
        list.filter { 
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            sdf.timeZone = boliviaZone
            val logDay = sdf.format(Date(it.timestamp))
            logDay == today && (it.action.contains("PAGO") || it.action.contains("ABONO"))
        }.sumOf { it.amount }
    }.stateIn(viewModelScope, SharingStarted.Lazily, 0.0)

    val totalDebt: StateFlow<Double> = _loans.map { it.filter { l -> l.remainingAmount > 0 }.sumOf { l -> l.remainingAmount } }
        .stateIn(viewModelScope, SharingStarted.Lazily, 0.0)

    val historyLogs: StateFlow<List<LoanLog>> = combine(_logs, _historyDate) { logs, date ->
        logs.filter { 
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            sdf.timeZone = boliviaZone
            sdf.format(Date(it.timestamp)) == date && it.action != "GASTO" 
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val historySummary: StateFlow<String> = combine(historyLogs, _historyDate) { logs, _ ->
        val collectionLogs = logs.filter { it.action.contains("PAGO") || it.action.contains("ABONO") }
        val total = collectionLogs.sumOf { it.amount }
        val clientCount = collectionLogs.map { it.loanId }.distinct().size
        val amountStr = String.format(Locale.US, "%.2f", total)
        "💰 Total: $" + amountStr + "  |  👥 Clientes: " + clientCount
    }.stateIn(viewModelScope, SharingStarted.Lazily, "")

    val currentUserEmail: String? get() = auth.currentUser?.email

    init {
        viewModelScope.launch { firestoreManager.getLoans().collect { _loans.value = it } }
        viewModelScope.launch { firestoreManager.getLogs().collect { _logs.value = it } }
    }

    fun onSearchQueryChange(newQuery: String) { _searchQuery.value = newQuery }
    fun toggleShowFinished() { _showFinished.value = !_showFinished.value }
    fun onFrequencyChange(freq: Frequency) { _selectedFrequency.value = freq }
    fun onHistoryDateChange(date: String) { _historyDate.value = date }

    fun addLoan(
        contentResolver: ContentResolver, name: String, phone: String, address: String, 
        principal: Double, interestRate: Double, totalAmount: Double, installments: Int, lateFee: Double, startDate: Long, 
        endDate: Long, frequency: Frequency, photoUri: Uri?, idCardUri: Uri?, 
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val photoUrl = photoUri?.let { storageManager.uploadPhoto(contentResolver, it, "profile_photos") } ?: ""
                val idCardUrl = idCardUri?.let { storageManager.uploadPhoto(contentResolver, it, "id_cards") } ?: ""
                val payment = if (installments > 0) totalAmount / installments else totalAmount
                val loan = Loan(
                    name = name, phone = phone, address = address, 
                    principalAmount = principal, interestRate = interestRate, 
                    totalAmount = totalAmount, remainingAmount = totalAmount,
                    frequency = if (frequency == Frequency.ALL) Frequency.DAILY else frequency, installments = installments, paymentAmount = payment, lateFeeRate = lateFee,
                    createdBy = currentUserEmail ?: "Anon", startDate = startDate, endDate = endDate,
                    photoUrl = photoUrl, idCardPhotoUrl = idCardUrl
                )
                firestoreManager.saveLoan(loan)
                addLog(loan.id, loan.name, "CREACIÓN", 0.0)
                withContext(Dispatchers.Main) { onComplete(true) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onComplete(false) }
            }
        }
    }

    fun updateLoanDetails(contentResolver: ContentResolver, loan: Loan, name: String, phone: String, address: String, photoUri: Uri?, idCardUri: Uri?) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val photoUrl = photoUri?.let { storageManager.uploadPhoto(contentResolver, it, "profile_photos") } ?: loan.photoUrl
                val idCardUrl = idCardUri?.let { storageManager.uploadPhoto(contentResolver, it, "id_cards") } ?: loan.idCardPhotoUrl
                val updated = loan.copy(name = name, phone = phone, address = address, photoUrl = photoUrl, idCardPhotoUrl = idCardUrl)
                firestoreManager.saveLoan(updated)
                addLog(loan.id, name, "DATOS EDITADOS", 0.0)
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    fun markDateStatus(loan: Loan, dateKey: String, clickedStatus: PaymentStatus) {
        val currentLoans = _loans.value
        val loanIndex = currentLoans.indexOfFirst { it.id == loan.id }
        if (loanIndex == -1) return
        val target = currentLoans[loanIndex]
        val newMap = target.statusPerDay.toMutableMap()
        val oldStatus = newMap[dateKey]
        val finalStatus = if (oldStatus == clickedStatus.name) PaymentStatus.PENDING else clickedStatus

        var newRemaining = target.remainingAmount
        var newMissed = target.missedDays
        var newCompleted = target.completedInstallments
        var newEndDate = target.endDate

        val statusLogId = "${target.id}_$dateKey"

        if (oldStatus != null) {
            when (oldStatus) {
                "PAID" -> { 
                    val log = _logs.value.find { it.id == statusLogId }
                    val amountToRestore = log?.amount ?: target.paymentAmount
                    newRemaining += amountToRestore
                    newCompleted-- 
                }
                "MISSED" -> { 
                    newRemaining -= target.lateFeeRate; newMissed--
                    val cal = Calendar.getInstance(boliviaZone); cal.timeInMillis = newEndDate
                    when(target.frequency) {
                        Frequency.DAILY -> cal.add(Calendar.DAY_OF_YEAR, -1)
                        Frequency.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, -1)
                        Frequency.MONTHLY -> cal.add(Calendar.MONTH, -1)
                        else -> {}
                    }
                    newEndDate = cal.timeInMillis
                }
            }
        }

        when (finalStatus) {
            PaymentStatus.PAID -> {
                val amountToPay = minOf(newRemaining, target.paymentAmount)
                newRemaining = (newRemaining - amountToPay).coerceAtLeast(0.0)
                newCompleted++; newMap[dateKey] = "PAID"
                viewModelScope.launch { addLog(target.id, target.name, "PAGO FECHA", amountToPay, dateKey, statusLogId) }
            }
            PaymentStatus.MISSED -> {
                newRemaining += target.lateFeeRate; newMissed++
                val cal = Calendar.getInstance(boliviaZone); cal.timeInMillis = newEndDate
                when(target.frequency) {
                    Frequency.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
                    Frequency.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                    Frequency.MONTHLY -> cal.add(Calendar.MONTH, 1)
                    else -> {}
                }
                newEndDate = cal.timeInMillis
                newMap[dateKey] = "MISSED"
                viewModelScope.launch { addLog(target.id, target.name, "ATRASO FECHA", target.lateFeeRate, dateKey, statusLogId) }
            }
            PaymentStatus.PENDING -> {
                newMap.remove(dateKey)
                viewModelScope.launch { firestoreManager.deleteLog(statusLogId) }
            }
        }

        val updated = target.copy(remainingAmount = newRemaining, missedDays = newMissed, completedInstallments = newCompleted, endDate = newEndDate, statusPerDay = newMap)
        val newList = currentLoans.toMutableList(); newList[loanIndex] = updated; _loans.value = newList
        viewModelScope.launch { firestoreManager.saveLoan(updated) }
    }

    fun addAbono(loan: Loan, amount: Double) {
        viewModelScope.launch {
            val updated = loan.copy(remainingAmount = (loan.remainingAmount - amount).coerceAtLeast(0.0))
            firestoreManager.saveLoan(updated)
            addLog(loan.id, loan.name, "ABONO", amount)
        }
    }

    fun deleteLoan(loan: Loan) {
        viewModelScope.launch { firestoreManager.deleteLoan(loan.id); addLog(loan.id, loan.name, "ELIMINADO", 0.0) }
    }

    fun undoLog(loan: Loan, log: LoanLog) {
        viewModelScope.launch(Dispatchers.IO) {
            var newRemaining = loan.remainingAmount
            var newMissed = loan.missedDays
            var newCompleted = loan.completedInstallments
            var newEndDate = loan.endDate
            val newMap = loan.statusPerDay.toMutableMap()

            when (log.action) {
                "ABONO" -> {
                    newRemaining += log.amount
                }
                "PAGO FECHA" -> {
                    newRemaining += log.amount
                    newCompleted--
                    newMap.remove(log.targetDate)
                }
                "ATRASO FECHA" -> {
                    newRemaining -= log.amount // lateFee
                    newMissed--
                    newMap.remove(log.targetDate)
                    val cal = Calendar.getInstance(boliviaZone); cal.timeInMillis = newEndDate
                    when(loan.frequency) {
                        Frequency.DAILY -> cal.add(Calendar.DAY_OF_YEAR, -1)
                        Frequency.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, -1)
                        Frequency.MONTHLY -> cal.add(Calendar.MONTH, -1)
                        else -> {}
                    }
                    newEndDate = cal.timeInMillis
                }
                else -> return@launch // Cannot undo CREACIÓN or others directly
            }
            
            val updated = loan.copy(
                remainingAmount = newRemaining, 
                missedDays = newMissed, 
                completedInstallments = newCompleted, 
                endDate = newEndDate, 
                statusPerDay = newMap
            )
            firestoreManager.saveLoan(updated)
            firestoreManager.deleteLog(log.id)
            val currentLoans = _loans.value.toMutableList()
            val idx = currentLoans.indexOfFirst { it.id == loan.id }
            if (idx != -1) {
                currentLoans[idx] = updated
                _loans.value = currentLoans
            }
        }
    }

    private suspend fun addLog(loanId: String, name: String, act: String, amt: Double, date: String = "", customId: String? = null) {
        val log = LoanLog(
            id = customId ?: UUID.randomUUID().toString(),
            loanId = loanId,
            loanName = name,
            action = act,
            amount = amt,
            userName = currentUserEmail ?: "Anon",
            targetDate = date
        )
        firestoreManager.addLog(log)
    }

    fun signOut() { auth.signOut() }
}
