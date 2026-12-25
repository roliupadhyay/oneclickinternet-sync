package com.oneclick.adminsync.ui.dashboard

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oneclick.adminsync.R
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.util.Locale

// Exact official light-mode A4 corporate invoice palette matching oneclickinternetbroadbandservices.com
private val InvoiceWhite = Color(0xFFFFFFFF)
private val InvoiceSlateDark = Color(0xFF0F172A)
private val InvoiceSlateMuted = Color(0xFF475569)
private val InvoiceSlateSubtle = Color(0xFF64748B)
private val InvoiceSkyAccent = Color(0xFF0284C7)
private val InvoiceSkyTint = Color(0xFFF0F9FF)
private val InvoiceCardBg = Color(0xFFF8FAFC)
private val InvoiceBorder = Color(0xFF94A3B8)
private val InvoiceBorderLight = Color(0xFFE2E8F0)
private val InvoicePaidBg = Color(0xFFECFDF5)
private val InvoicePaidText = Color(0xFF047857)
private val InvoicePaidBorder = Color(0xFF10B981)
private val InvoicePendingBg = Color(0xFFFFFBEB)
private val InvoicePendingText = Color(0xFFB45309)
private val InvoicePendingBorder = Color(0xFFF59E0B)
private val WhatsAppGreen = Color(0xFF16A34A)

@Composable
fun InvoicePreviewDialog(
    item: TransactionItem,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dateStr = remember(item) { InvoicePdfHelper.formatDate(item) }
    val amountStr = remember(item) { InvoicePdfHelper.formatInr(item.amount) }
    val amountWords = remember(item) { InvoicePdfHelper.amountInWords(item.amount) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler { onDismiss() }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp),
            shape = RoundedCornerShape(18.dp),
            color = InvoiceWhite,
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Top #0284C7 corporate letterhead bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(InvoiceSkyAccent)
                )

                // Dialog toolbar with top-left "← Back" button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        TopLeftBackButton(
                            onClick = onDismiss,
                            testTag = "invoice_preview_back_button",
                            containerColor = Color(0xFFF1F5F9),
                            borderColor = InvoiceBorderLight,
                            contentColor = InvoiceSlateDark
                        )
                        Text(
                            text = "Official A4 Invoice Preview",
                            color = InvoiceSlateSubtle,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_invoice_preview")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close receipt preview",
                            tint = InvoiceSlateDark
                        )
                    }
                }

                // Scrollable Crisp White Corporate Invoice Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Top Letterhead
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_oneclick_logo),
                                contentDescription = "OneClick Fiber Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ONECLICK INTERNET BROADBAND SERVICES",
                                    color = InvoiceSlateDark,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 17.sp
                                )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Kalyan East - 421306 • High-Speed FTTH Fiber & IPTV",
                                color = InvoiceSlateMuted,
                                fontSize = 11.sp
                            )
                                Text(
                                    text = "Helpline: +91 7208749934 • oneclickinternetbroadbandservices.com",
                                    color = InvoiceSkyAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                color = if (item.isPaid) InvoicePaidBg else InvoicePendingBg,
                                border = BorderStroke(1.dp, if (item.isPaid) InvoicePaidBorder else InvoicePendingBorder),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = if (item.isPaid) "PAID" else item.status.uppercase(Locale.ROOT),
                                    color = if (item.isPaid) InvoicePaidText else InvoicePendingText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            if (item.isTestPayment) {
                                Surface(
                                    color = Color(0xFFE0F2FE),
                                    border = BorderStroke(1.dp, InvoiceSkyAccent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("invoice_test_payment_badge")
                                ) {
                                    Text(
                                        text = "TEST PAYMENT",
                                        color = InvoiceSkyAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = InvoiceSkyAccent, thickness = 1.5.dp)

                    // Billed To Card
                    Surface(
                        color = InvoiceWhite,
                        border = BorderStroke(1.dp, InvoiceBorder),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InvoiceSkyTint)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "BILLED TO",
                                    color = InvoiceSkyAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            HorizontalDivider(color = InvoiceBorder)
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                InvoiceRow("Customer Name", item.customerName, boldValue = true)
                                InvoiceRow("User ID", item.userId.ifBlank { "-" })
                                InvoiceRow("Mobile Number", item.mobileNumber.ifBlank { "-" })
                                InvoiceRow("Full Address", item.displayAddress)
                            }
                        }
                    }

                    // Invoice Details Card
                    Surface(
                        color = InvoiceCardBg,
                        border = BorderStroke(1.dp, InvoiceBorder),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InvoiceSkyTint)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "INVOICE DETAILS",
                                    color = InvoiceSkyAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            HorizontalDivider(color = InvoiceBorder)
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                InvoiceRow("Receipt / Invoice No.", item.displayInvoiceNo, boldValue = true)
                                InvoiceRow("Billing Date & Time", dateStr)
                                InvoiceRow("Payment Mode", item.paymentMethod, boldValue = true)
                                InvoiceRow("Bank UTR / Ref No.:", item.displayRefId, boldValue = true, boldLabel = true)
                            }
                        }
                    }

                    // Bordered Itemized Table with No Extra GST + Grand Total
                    Surface(
                        color = InvoiceWhite,
                        border = BorderStroke(1.dp, InvoiceBorder),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InvoiceSkyTint)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Plan / Service Description",
                                    color = InvoiceSlateDark,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Amount",
                                    color = InvoiceSlateDark,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            HorizontalDivider(color = InvoiceBorder)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayDescription,
                                        color = InvoiceSlateDark,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Speed / Validity: ${item.displayValidity}",
                                        color = InvoiceSlateMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = amountStr,
                                    color = InvoiceSlateDark,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            HorizontalDivider(color = InvoiceBorder)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "GST (Taxation): Not Applicable (No Extra GST)",
                                    color = InvoiceSlateMuted,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "₹0",
                                    color = InvoiceSlateMuted,
                                    fontSize = 11.sp
                                )
                            }

                            HorizontalDivider(color = InvoiceBorder)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InvoiceSkyTint)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "GRAND TOTAL (No Extra GST)",
                                    color = InvoiceSlateDark,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = amountStr,
                                    color = InvoiceSkyAccent,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    // Amount in Words
                    Surface(
                        color = InvoiceCardBg,
                        border = BorderStroke(1.dp, InvoiceBorder),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = "Amount in Words",
                                color = InvoiceSlateSubtle,
                                fontSize = 10.sp
                            )
                            Text(
                                text = amountWords,
                                color = InvoiceSlateDark,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Authorised Signatory Block & Corporate Round Stamp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "DECLARATION & SUPPORT",
                                color = InvoiceSkyAccent,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(text = "• All broadband plans carry No Extra GST.", color = InvoiceSlateMuted, fontSize = 9.5.sp)
                            Text(text = "• Support: +91 7208749934 (Kalyan East)", color = InvoiceSlateMuted, fontSize = 9.5.sp)
                            Text(text = "• Portal: oneclickinternetbroadbandservices.com", color = InvoiceSkyAccent, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Compose Corporate Stamp View
                            Surface(
                                modifier = Modifier.size(68.dp),
                                shape = RoundedCornerShape(34.dp),
                                color = Color(0xFFF0F9FF),
                                border = BorderStroke(1.5.dp, InvoiceSkyAccent)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "PAID",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = InvoiceSlateDark
                                        )
                                        Text(
                                            text = "• VERIFIED •",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF047857)
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = InvoiceWhite,
                                border = BorderStroke(1.dp, InvoiceBorder),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "For OneClick Internet Broadband Services",
                                        color = InvoiceSlateDark,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(110.dp)
                                            .height(1.dp)
                                            .background(InvoiceBorder)
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "Authorised Signatory",
                                        color = InvoiceSlateDark,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Footer
                    HorizontalDivider(color = InvoiceBorderLight)
                    Text(
                        text = "This is a computer-generated official receipt from OneClick Internet Broadband Services.",
                        color = InvoiceSlateSubtle,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 1-Tap Action Buttons: Print, Download PDF, Share on WhatsApp
                Surface(
                    color = InvoiceCardBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { InvoicePdfHelper.printInvoicePdf(context, item) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, InvoiceBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = InvoiceWhite,
                                contentColor = InvoiceSlateDark
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("invoice_print_button")
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Print Invoice", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                val pdfRes = InvoicePdfHelper.generateInvoicePdf(context, item)
                                pdfRes.fold(
                                    onSuccess = { file ->
                                        val saved = InvoicePdfHelper.downloadPdfToDevice(context, file)
                                        saved.fold(
                                            onSuccess = { msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            },
                                            onFailure = { err ->
                                                Toast.makeText(context, "Download failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(context, "PDF error: ${err.message}", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = InvoiceSkyAccent,
                                contentColor = InvoiceWhite
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("invoice_download_pdf_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Download PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }

                        Button(
                            onClick = { InvoicePdfHelper.shareInvoiceOnWhatsApp(context, item) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WhatsAppGreen,
                                contentColor = InvoiceWhite
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("invoice_whatsapp_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("WhatsApp", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InvoiceRow(
    label: String,
    value: String,
    boldValue: Boolean = false,
    boldLabel: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = if (boldLabel) InvoiceSlateDark else InvoiceSlateSubtle,
            fontSize = 11.sp,
            fontWeight = if (boldLabel) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.widthIn(min = 96.dp, max = 136.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            color = InvoiceSlateDark,
            fontSize = 11.sp,
            fontWeight = if (boldValue) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}
