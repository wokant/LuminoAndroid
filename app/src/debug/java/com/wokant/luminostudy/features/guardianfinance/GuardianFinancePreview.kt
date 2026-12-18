package com.wokant.luminostudy.features.guardianfinance

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

private object FinancePreviewRepository : GuardianFinanceRepository {
    override suspend fun summary(school: String, student: String, year: String?) = FinanceSummary(
        listOf(FinanceYear("year", "2026")), FinanceYear("year", "2026"), FinanceTotals("120", "20", "0", "100", "0", 0))
    override suspend fun obligations(school: String, student: String, year: String?, status: String?, page: Int) =
        FinancePage(listOf(FinanceObligation("charge", "Matrícula", "120.00", "100.00", "COP", "PENDING", "20.00", "0.00", null)), 1, 20, 1)
    override suspend fun payments(school: String, student: String, year: String?, status: String?, page: Int) =
        FinancePage<FinancePayment>(emptyList(), 1, 20, 0)
    override suspend fun obligation(school: String, student: String, id: String): FinanceObligationDetail = error("Preview")
    override suspend fun payment(school: String, student: String, id: String): FinancePaymentDetail = error("Preview")
}

@Preview(showBackground = true)
@Composable
private fun GuardianFinancePreview() {
    GuardianFinanceContent(FinancePreviewRepository, "guardian", "school", "student") {}
}
