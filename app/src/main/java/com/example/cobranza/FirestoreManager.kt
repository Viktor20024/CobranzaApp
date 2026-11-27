package com.example.cobranza

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirestoreManager {
    private val db = FirebaseFirestore.getInstance()
    private val loansCollection = db.collection("loans")
    private val logsCollection = db.collection("logs")

    fun getLoans(): Flow<List<Loan>> = callbackFlow {
        val subscription = loansCollection.addSnapshotListener { snapshot, _ ->
            if (snapshot != null) {
                val loans = snapshot.toObjects(Loan::class.java)
                trySend(loans)
            }
        }
        awaitClose { subscription.remove() }
    }

    fun getLogs(): Flow<List<LoanLog>> = callbackFlow {
        val subscription = logsCollection.orderBy("timestamp", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null) {
                    val logs = snapshot.toObjects(LoanLog::class.java)
                    trySend(logs)
                }
            }
        awaitClose { subscription.remove() }
    }

    suspend fun saveLoan(loan: Loan) {
        loansCollection.document(loan.id).set(loan).await()
    }

    suspend fun deleteLoan(loanId: String) {
        loansCollection.document(loanId).delete().await()
    }

    suspend fun addLog(log: LoanLog) {
        logsCollection.document(log.id).set(log).await()
    }

    suspend fun deleteLog(logId: String) {
        logsCollection.document(logId).delete().await()
    }
}
