package com.oneclick.adminsync.ui.dashboard

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun InvoicePreviewDialog(
    item: TransactionItem,
    onDismiss: () -> Unit,
    onHome: () -> Unit = onDismiss
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var generatedPdfFile by remember(item) { mutableStateOf<File?>(null) }
    var isGeneratingPdf by remember(item) { mutableStateOf(true) }

    LaunchedEffect(item) {
        isGeneratingPdf = true
        withContext(Dispatchers.IO) {
            InvoicePdfHelper.generateInvoicePdfAsync(context, item).fold(
                onSuccess = { file ->
                    generatedPdfFile = file
                },
                onFailure = { _ ->
                }
            )
        }
        isGeneratingPdf = false
    }

    if (isGeneratingPdf) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BackHandler { onDismiss() }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
                    .padding(24.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF0F172A),
                shadowElevation = 16.dp
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(color = Color(0xFF38BDF8))
                    Text(
                        text = "Generating A4 Corporate PDF Invoice...",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }

    val file = generatedPdfFile
    if (file != null && file.exists()) {
        val fileName = "OneClick_Invoice_${item.displayInvoiceNo}.pdf"
        val source = PreviewFileSource.LocalFile(
            file = file,
            title = "A4 Corporate Invoice",
            subtitle = "${item.customerName} (${item.userId}) • ${InvoicePdfHelper.formatInr(item.amount)}",
            mimeType = "application/pdf",
            suggestedFileName = fileName,
            isPdfHint = true,
            shareSubject = "OneClick Invoice ${item.displayInvoiceNo} • ${InvoicePdfHelper.COMPANY_FULL_ADDRESS}",
            shareText = InvoicePdfHelper.buildInvoiceShareCaption(item)
        )
        UnifiedFilePreviewDialog(
            source = source,
            onDismiss = onDismiss,
            onHome = onHome,
            statusBadgeText = when {
                item.pendingBalance > 0.0 -> "PARTIAL / BALANCE DUE"
                item.isPaid -> "PAID"
                else -> item.status.uppercase(Locale.ROOT)
            },
            statusBadgeColor = if (item.isPaid && item.pendingBalance <= 0.0) Color(0xFF048A5B) else Color(0xFFD97706),
            isTestPaymentBadge = item.isTestPayment,
            saveAsTestTag = "invoice_save_as_button",
            saveToDownloadsTestTag = "invoice_download_pdf_button",
            shareTestTag = "invoice_share_pdf_button",
            extraBottomActions = { _, _ ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                InvoicePdfHelper.sendWhatsAppReceiptAsync(context, item)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF16A34A),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("invoice_whatsapp_receipt_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("📲 WhatsApp Receipt", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                InvoicePdfHelper.printInvoicePdfAsync(context, item)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFF64748B)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xFF1E293B),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(0.75f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("invoice_print_button")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Print", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        )
        return
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler { onDismiss() }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 780.dp)
                .padding(horizontal = 10.dp, vertical = 14.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Could not generate invoice PDF file.", color = Color.Red, fontWeight = FontWeight.Bold)
                Button(onClick = onDismiss) { Text("Close") }
            }
        }
    }
}
