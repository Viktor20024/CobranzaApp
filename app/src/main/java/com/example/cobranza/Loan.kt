package com.example.cobranza

import java.util.UUID

enum class Frequency {
    ALL, DAILY, WEEKLY, MONTHLY
}

enum class PaymentStatus {
    PAID, MISSED, PENDING
}

data class Loan(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val photoUrl: String = "",
    val idCardPhotoUrl: String = "",
    val principalAmount: Double = 0.0,
    val interestRate: Double = 0.0,
    val totalAmount: Double = 0.0,
    val remainingAmount: Double = 0.0,
    val frequency: Frequency = Frequency.DAILY,
    val installments: Int = 0,
    val completedInstallments: Int = 0,
    val paymentAmount: Double = 0.0,
    val missedDays: Int = 0,
    val lateFeeRate: Double = 10.0,
    val createdBy: String = "",
    val startDate: Long = System.currentTimeMillis(),
    val endDate: Long = System.currentTimeMillis(),
    val statusPerDay: Map<String, String> = emptyMap() // Key: "yyyy-MM-dd", Value: "PAID" or "MISSED"
)

data class LoanLog(
    val id: String = UUID.randomUUID().toString(),
    val loanId: String = "",
    val loanName: String = "",
    val action: String = "", // "PAID", "MISSED", "UNDO_PAID", "UNDO_MISSED", "ABONO", "CREACION", "ELIMINACION"
    val amount: Double = 0.0,
    val timestamp: Long = System.currentTimeMillis(),
    val userName: String = "",
    val targetDate: String = "" // The specific date of the payment/miss
)
