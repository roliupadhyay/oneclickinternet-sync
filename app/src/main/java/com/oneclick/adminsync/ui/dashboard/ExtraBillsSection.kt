package com.oneclick.adminsync.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.BroadbandPlanCatalog
import com.oneclick.adminsync.data.model.DailyCollectionSummary
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.pdf.InvoicePdfHelper

fun LazyListScope.generatedExtraBillsItems(
    bills: List<TransactionItem>,
    onEditBill: (TransactionItem) -> Unit,
    onRegenerateBill: (TransactionItem) -> Unit,
    onOpenPdf: (TransactionItem) -> Unit,
    onDeleteBill: ((TransactionItem) -> Unit)? = null,
    dailySummary: DailyCollectionSummary? = null,
    selectedDateKey: String = "",
    onDateSelected: ((String) -> Unit)? = null
) {
    if (dailySummary != null && onDateSelected != null && selectedDateKey.isNotBlank()) {
        item(key = "extra_bills_hisab_kitab_card") {
            DailyHisabKitabCard(
                summary = dailySummary,
                selectedDateKey = selectedDateKey,
                onDateSelected = onDateSelected,
                compact = true
            )
        }
    }
    if (bills.isEmpty()) return

    item(key = "extra_bills_section_header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Generated Bills History (${bills.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Registered customers only • Non-collection A4 PDF archive",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF0D9488)
                )
            }
        }
    }

    items(bills, key = { "manual_bill_${it.collection}_${it.id}" }) { bill ->
        GeneratedExtraBillCard(
            bill = bill,
            onEdit = { onEditBill(bill) },
            onRegenerate = { onRegenerateBill(bill) },
            onOpenPdf = { onOpenPdf(bill) },
            onDelete = if (onDeleteBill != null) ({ onDeleteBill(bill) }) else null
        )
    }
}

@Composable
private fun GeneratedExtraBillCard(
    bill: TransactionItem,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onOpenPdf: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val isNonCollection = bill.isExtraBill || bill.excludeFromCollection || bill.collection == "extra_bills"
    val accent = if (isNonCollection) Color(0xFF0D9488) else Color(0xFF2563EB)
    val activationLabel = if (bill.serviceStartDate.isNotBlank()) {
        BroadbandPlanCatalog.formatDisplayDate(bill.serviceStartDate)
    } else {
        InvoicePdfHelper.resolveServiceStartDate(bill)
    }
    val expiryLabel = if (bill.serviceEndDate.isNotBlank()) {
        BroadbandPlanCatalog.formatDisplayDate(bill.serviceEndDate)
    } else {
        InvoicePdfHelper.resolveServiceEndDate(bill)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("extra_bill_card_${bill.collection}_${bill.id}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = bill.customerName.ifBlank { "Customer" },
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${bill.userId} • ${bill.mobileNumber.ifBlank { "No Mobile" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = TransactionItem.sanitizeInvoiceLabel(bill.planType).ifBlank { "Broadband Internet Subscription" },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = InvoicePdfHelper.formatInr(bill.amount),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = accent
                        )
                        val isPartial = bill.pendingBalance > 0.0 || bill.status.equals("Partial", ignoreCase = true)
                        Surface(
                            color = (if (isPartial) Color(0xFFD97706) else accent).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = when {
                                    isPartial -> "BALANCE DUE"
                                    bill.collection == "billing_ledger" -> "LEDGER • PAID"
                                    isNonCollection -> "NON-COLLECTION"
                                    else -> "BROADBAND"
                                },
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPartial) Color(0xFFB45309) else accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_extra_bill_${bill.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete bill permanently",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (bill.hasSuppliedRouter) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF4F46E5).copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Router,
                            contentDescription = "Router supplied",
                            tint = Color(0xFF4338CA),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${bill.displayRouterCategory}: ${bill.displayRouterModel}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF3730A3),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Act: $activationLabel",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Exp: $expiryLabel",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                    Text(
                        text = bill.displayGatewayMode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            if (bill.pendingBalance > 0.0) {
                val paidShown = if (bill.paidAmount >= 0.0) bill.paidAmount else (bill.amount - bill.pendingBalance).coerceAtLeast(0.0)
                val dueSuffix = if (bill.promiseDate.isNotBlank()) " • Promise: ${bill.promiseDate}" else ""
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFFEF3C7),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Paid: ${InvoicePdfHelper.formatInr(paidShown)} • Due: ${InvoicePdfHelper.formatInr(bill.pendingBalance)}$dueSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFB45309),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            val monthsNote = if (bill.baseMonths > 0 || bill.extraFreeMonths > 0) {
                " • ${bill.baseMonths}M + ${bill.extraFreeMonths}M Free"
            } else ""
            Text(
                text = "${bill.displayInvoiceNo} • UTR: ${bill.displayRefId} • ${bill.status}$monthsNote",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onRegenerate,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("regenerate_bill_btn_${bill.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Autorenew,
                        contentDescription = "Regenerate New Bill",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Regenerate New Bill",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(0.8f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("edit_bill_btn_${bill.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit Bill",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Button(
                    onClick = onOpenPdf,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(0.75f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pdf_bill_btn_${bill.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureAsPdf,
                        contentDescription = "Open A4 PDF",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}
