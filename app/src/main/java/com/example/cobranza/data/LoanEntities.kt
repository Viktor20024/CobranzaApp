package com.example.cobranza.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.cobranza.Frequency

@Entity(tableName = "loans")
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val totalAmount: Double,
    val remainingAmount: Double,
    val frequency: Frequency,
    val totalInstallments: Int,
    val completedInstallments: Int = 0,
    val paymentPerInstallment: Double,
    val lateFeeRate: Double,
    val missedDays: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "payment_logs")
data class PaymentLog(
    @PrimaryKey(autoGenerate = true) val logId: Int = 0,
    val loanId: Int,
    val amount: Double,
    val date: Long = System.currentTimeMillis(),
    val type: String // "PAYMENT" or "LATE_FEE"
)
