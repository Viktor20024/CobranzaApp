package com.example.cobranza.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans ORDER BY createdAt DESC")
    fun getAllLoans(): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loans WHERE id = :id")
    suspend fun getLoanById(id: Int): LoanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLoan(loan: LoanEntity)

    @Update
    suspend fun updateLoan(loan: LoanEntity)

    @Delete
    suspend fun deleteLoan(loan: LoanEntity)

    @Insert
    suspend fun insertPaymentLog(log: PaymentLog)

    @Query("SELECT * FROM payment_logs WHERE loanId = :loanId ORDER BY date DESC")
    fun getLogsForLoan(loanId: Int): Flow<List<PaymentLog>>
}
