package com.oneclick.adminsync.ui.dashboard

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oneclick.adminsync.R
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.util.Locale

private val InvWhite = Color(0xFFFFFFFF)
private val InvSlateDark = Color(0xFF0F172A)
private val InvSlateMuted = Color(0xFF475569)
private val InvSlateSubtle = Color(0xFF64748B)
private val InvCardBg = Color(0xFFF8FAFC)
private val InvBorder = Color(0xFF64748B)
private val InvBorderLight = Color(0xFFCBD5E1)
private val InvPendingSolid = Color(0xFFD97706)
private val InvFailedSolid = Color(0xFFDC2626)
private val WhatsAppGreen = Color(0xFF16A34A)

@Composable
fun InvoicePreviewDialog(
    item: TransactionItem,
    onDismiss: () -> Unit,
    onHome: () -> Unit = onDismiss
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isPdfBusy by remember { mutableStateOf(false) }
    val shortDateStr = remember(item) { InvoicePdfHelper.formatShortDate(item) }
    val startDate = remember(item) { InvoicePdfHelper.resolveServiceStartDate(item) }
    val endDate = remember(item) { InvoicePdfHelper.resolveServiceEndDate(item) }
    val amountStr = remember(item) { InvoicePdfHelper.formatInr(item.amount) }
    val amountWords = remember(item) { InvoicePdfHelper.amountInWords(item.amount) }
    val stampStatus = remember(item) { InvoicePdfHelper.resolveStampStatusText(item) }

    val statusText = if (item.isPaid) "PAID" else item.status.uppercase(Locale.ROOT)
    val isFailed = statusText.contains("FAIL") || statusText.contains("CANCEL")
    val solidStatusBg = when {
        item.isPaid -> CorporatePaidSolid
        isFailed -> InvFailedSolid
        else -> InvPendingSolid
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
            color = InvWhite,
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Dialog toolbar with top-left Back button and 48dp Close target
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(InvCardBg)
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        TopLeftBackButton(
                            onClick = onDismiss,
                            testTag = "invoice_preview_back_button",
                            containerColor = InvWhite,
                            borderColor = InvBorderLight,
                            contentColor = InvSlateDark
                        )
                        Text(
                            text = "A4 Invoice Preview",
                            color = InvSlateMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        com.oneclick.adminsync.ui.components.TopRightHomeButton(
                            onClick = onHome,
                            testTag = "invoice_preview_home_button"
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_invoice_preview")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close invoice preview",
                                tint = InvSlateDark
                            )
                        }
                    }
                }
                HorizontalDivider(color = InvBorderLight, thickness = 1.dp)

                // Scrollable Exact Screenshot Corporate Invoice Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .background(InvWhite)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 1. Top Corporate Header & Wave Banner
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            if (maxWidth >= 500.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CorporateBrandBlock(modifier = Modifier.weight(1f))
                                    Spacer(modifier = Modifier.width(12.dp))
                                    InvoiceHeaderWaveBanner(
                                        modifier = Modifier
                                            .width(190.dp)
                                            .height(62.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CorporateBrandBlock(modifier = Modifier.fillMaxWidth())
                                    InvoiceHeaderWaveBanner(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = InvBorderLight, thickness = 1.dp)

                        // 2. Centered Title + Solid Green PAID Pill
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            if (maxWidth >= 460.dp) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (item.isTestPayment) {
                                        Surface(
                                            color = CorporateTintHeader,
                                            border = BorderStroke(1.dp, CorporateRoyalBlue),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .testTag("invoice_test_payment_badge")
                                        ) {
                                            Text(
                                                text = "TEST PAYMENT",
                                                color = CorporateRoyalBlue,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "OFFICIAL INVOICE / PAYMENT RECEIPT",
                                        color = CorporatePurpleTitle,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.4.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                    Surface(
                                        color = solidStatusBg,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.align(Alignment.CenterEnd)
                                    ) {
                                        Text(
                                            text = statusText,
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.5.dp)
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "OFFICIAL INVOICE / PAYMENT RECEIPT",
                                        color = CorporatePurpleTitle,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (item.isTestPayment) {
                                            Surface(
                                                color = CorporateTintHeader,
                                                border = BorderStroke(1.dp, CorporateRoyalBlue),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.testTag("invoice_test_payment_badge")
                                            ) {
                                                Text(
                                                    text = "TEST PAYMENT",
                                                    color = CorporateRoyalBlue,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Surface(color = solidStatusBg, shape = RoundedCornerShape(12.dp)) {
                                            Text(
                                                text = statusText,
                                                color = Color.White,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Structured 2-Column Bordered Grid
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, InvBorder)
                        ) {
                            if (maxWidth >= 480.dp) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min)
                                ) {
                                    LeftInvoiceDetailsBox(
                                        item = item,
                                        shortDate = shortDateStr,
                                        startDate = startDate,
                                        endDate = endDate,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .background(InvBorder)
                                    )
                                    RightPartyBoxes(
                                        item = item,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    LeftInvoiceDetailsBox(
                                        item = item,
                                        shortDate = shortDateStr,
                                        startDate = startDate,
                                        endDate = endDate,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    HorizontalDivider(color = InvBorder, thickness = 1.dp)
                                    RightPartyBoxes(
                                        item = item,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        // 4. Middle Payment Strip (OneClick Fiber Card + White Bordered Pills)
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            if (maxWidth >= 480.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    InvoiceMiddleWifiCard(
                                        modifier = Modifier
                                            .width(226.dp)
                                            .height(86.dp)
                                    )
                                    AcceptedPaymentOptionsPanel(modifier = Modifier.weight(1f))
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    InvoiceMiddleWifiCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(84.dp)
                                    )
                                    AcceptedPaymentOptionsPanel(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }

                        // 5. Bordered 7-Column Item Table with Full Blue-Purple Gradient Header
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                if (maxWidth < 620.dp) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "ITEMIZED BILL SUMMARY",
                                            color = CorporateRoyalBlue,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Scroll table →",
                                            color = InvSlateSubtle,
                                            fontSize = 9.sp
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                UnifiedItemTable(item = item)
                            }
                        }

                        // 6. Exact 2-Column Bottom Summary: Left (Figures + Words + Status Strip) | Right (Roshan Signature + Stamp Card)
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            if (maxWidth >= 500.dp) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1.32f)
                                            .fillMaxHeight(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(IntrinsicSize.Min),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            SummaryValueBox(
                                                title = "Total Invoice Value\n(In Figures)",
                                                value = amountStr,
                                                isFigure = true,
                                                modifier = Modifier
                                                    .weight(0.38f)
                                                    .fillMaxHeight()
                                            )
                                            SummaryValueBox(
                                                title = "Total Invoice Value\n(In Words)",
                                                value = amountWords,
                                                isFigure = false,
                                                modifier = Modifier
                                                    .weight(0.62f)
                                                    .fillMaxHeight()
                                            )
                                        }
                                        PaymentStatusStripBox(item = item, modifier = Modifier.fillMaxWidth())
                                    }
                                    UnifiedSignatureAndStampCard(
                                        stampStatus = stampStatus,
                                        isPaid = item.isPaid,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SummaryValueBox(
                                            title = "Total Invoice Value\n(In Figures)",
                                            value = amountStr,
                                            isFigure = true,
                                            modifier = Modifier
                                                .weight(0.4f)
                                                .fillMaxHeight()
                                        )
                                        SummaryValueBox(
                                            title = "Total Invoice Value\n(In Words)",
                                            value = amountWords,
                                            isFigure = false,
                                            modifier = Modifier
                                                .weight(0.6f)
                                                .fillMaxHeight()
                                        )
                                    }
                                    PaymentStatusStripBox(item = item, modifier = Modifier.fillMaxWidth())
                                    UnifiedSignatureAndStampCard(
                                        stampStatus = stampStatus,
                                        isPaid = item.isPaid,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "This is a computer-generated official invoice / payment receipt from OneClick Internet Broadband Services.",
                            color = InvSlateMuted,
                            fontSize = 9.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 7. Full-width Blue -> Indigo -> Purple Footer Bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(CorporateRoyalBlue, CorporateIndigo, CorporatePurple)
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = InvoicePdfHelper.COMPANY_FOOTER_LINE1,
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = InvoicePdfHelper.COMPANY_FOOTER_LINE2,
                            color = Color(0xFFE0E7FF),
                            fontSize = 9.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Bottom 1-Tap Action Bar: Save PDF, Share PDF, 📲 WhatsApp Receipt, Print
                Surface(color = InvCardBg, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                enabled = !isPdfBusy,
                                onClick = {
                                    isPdfBusy = true
                                    scope.launch {
                                        try {
                                            InvoicePdfHelper.generateInvoicePdfAsync(context, item).fold(
                                                onSuccess = { file ->
                                                    InvoicePdfHelper.downloadPdfToDeviceAsync(context, file).fold(
                                                        onSuccess = { msg ->
                                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                        },
                                                        onFailure = { err ->
                                                            Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                                        }
                                                    )
                                                },
                                                onFailure = { err ->
                                                    Toast.makeText(context, "PDF error: ${err.message}", Toast.LENGTH_SHORT).show()
                                                }
                                            )
                                        } finally {
                                            isPdfBusy = false
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CorporateRoyalBlue,
                                    contentColor = InvWhite
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("invoice_download_pdf_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }

                            OutlinedButton(
                                enabled = !isPdfBusy,
                                onClick = {
                                    isPdfBusy = true
                                    scope.launch {
                                        try {
                                            InvoicePdfHelper.shareInvoicePdfAsync(context, item)
                                        } finally {
                                            isPdfBusy = false
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, CorporateRoyalBlue.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = InvWhite,
                                    contentColor = CorporateRoyalBlue
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("invoice_share_pdf_button")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                enabled = !isPdfBusy,
                                onClick = {
                                    isPdfBusy = true
                                    scope.launch {
                                        try {
                                            InvoicePdfHelper.sendWhatsAppReceiptAsync(context, item)
                                        } finally {
                                            isPdfBusy = false
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WhatsAppGreen,
                                    contentColor = InvWhite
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
                                enabled = !isPdfBusy,
                                onClick = {
                                    isPdfBusy = true
                                    scope.launch {
                                        try {
                                            InvoicePdfHelper.printInvoicePdfAsync(context, item)
                                        } finally {
                                            isPdfBusy = false
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, InvBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = InvWhite,
                                    contentColor = InvSlateDark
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
                }
            }
        }
    }
}

@Composable
private fun CorporateBrandBlock(modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(id = R.drawable.ic_oneclick_logo),
            contentDescription = "OneClick Internet Broadband Services logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = InvoicePdfHelper.COMPANY_NAME,
                color = CorporateNavyTitle,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 15.sp
            )
            Text(
                text = InvoicePdfHelper.COMPANY_SUBTITLE,
                color = InvSlateMuted,
                fontSize = 9.3.sp,
                lineHeight = 12.sp
            )
            Text(
                text = "Web: oneclickinternetbroadbandservices.com",
                color = CorporateRoyalBlue,
                fontSize = 9.3.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun LeftInvoiceDetailsBox(
    item: TransactionItem,
    shortDate: String,
    startDate: String,
    endDate: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.padding(top = 8.dp, bottom = 10.dp)) {
            GridKvRow("Nature of Service", "Broadband Internet / IPTV Services", boldValue = true, padH = 10.dp)
            GridKvRow("Invoice Number", item.displayInvoiceNo, boldValue = true, valueColor = CorporateRoyalBlue, padH = 10.dp)
            GridKvRow("Invoice Date", shortDate, boldValue = false, padH = 10.dp)
            GridKvRow("Customer User ID", item.userId.ifBlank { "-" }, boldValue = true, padH = 10.dp)
            GridKvRow("Track ID", item.displayTrackId, boldValue = false, padH = 10.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CorporateTintUtr)
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            ) {
                GridKvRow("Bank UTR No.", item.displayRefId, boldValue = true, valueColor = CorporateRoyalBlue, padH = 0.dp)
            }
            GridKvRow("Gateway Mode", item.displayGatewayMode, boldValue = true, padH = 10.dp)
        }

        Column(modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
            HorizontalDivider(
                color = InvBorderLight,
                thickness = 0.9.dp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            GridKvRow("Service Start Date", startDate, boldValue = true, valueColor = CorporateRoyalBlue, padH = 0.dp)
            GridKvRow("Service End Date", endDate, boldValue = true, valueColor = CorporateRoyalBlue, padH = 0.dp)
        }
    }
}

@Composable
private fun RightPartyBoxes(item: TransactionItem, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CorporateTintHeader)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "BILLED TO",
                color = CorporateIndigoLabel,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        HorizontalDivider(color = InvBorder, thickness = 1.dp)
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            GridKvRow("Customer Name", item.customerName.ifBlank { "OneClick Subscriber" }, boldValue = true)
            GridKvRow("Address", item.displayAddressWithoutPin, boldValue = true)
            GridKvRow("Pin Code", item.displayPinCode, boldValue = true)
            GridKvRow("Mobile Number", item.mobileNumber.ifBlank { "-" }, boldValue = true)
            GridKvRow("Email", item.customerEmail.ifBlank { "Not Provided" }, boldValue = true)
            GridKvRow("Provider", "OneClick Internet Broadband Services", boldValue = true, valueColor = CorporateRoyalBlue)
        }

        HorizontalDivider(color = InvBorder, thickness = 1.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CorporateTintHeader)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "INSTALLED / DELIVERED AT",
                color = CorporateIndigoLabel,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        HorizontalDivider(color = InvBorder, thickness = 1.dp)
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            GridKvRow("Customer Name", item.customerName.ifBlank { "OneClick Subscriber" }, boldValue = true)
            GridKvRow("Address", item.displayAddressWithoutPin, boldValue = true)
            GridKvRow("Pin Code", item.displayPinCode, boldValue = true)
            GridKvRow("Place of Supply", "Maharashtra", boldValue = true)
            GridKvRow("Contact Number", item.mobileNumber.ifBlank { "+91 7208749934" }, boldValue = true)
        }
    }
}

@Composable
private fun GridKvRow(
    label: String,
    value: String,
    boldValue: Boolean,
    valueColor: Color = InvSlateDark,
    padH: Dp = 0.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = padH, vertical = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = InvSlateSubtle,
            fontSize = 9.3.sp,
            lineHeight = 12.sp,
            modifier = Modifier.width(96.dp)
        )
        Text(
            text = ": ",
            color = InvSlateSubtle,
            fontSize = 9.3.sp,
            lineHeight = 12.sp
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 9.3.sp,
            lineHeight = 12.sp,
            fontWeight = if (boldValue) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AcceptedPaymentOptionsPanel(modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Accepted Online Payment Options:",
            color = InvSlateDark,
            fontSize = 9.8.sp,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PaymentOptionPill("UPI / QR Code", Modifier.weight(1f))
            PaymentOptionPill("RuPay / Debit & Credit Card", Modifier.weight(1.45f))
            PaymentOptionPill("Net Banking", Modifier.weight(0.95f))
        }
        Text(
            text = "Pay, renew or download official receipts anytime online via:",
            color = InvSlateMuted,
            fontSize = 8.8.sp,
            lineHeight = 11.sp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            InvoiceGlobeIcon(modifier = Modifier.size(15.dp))
            Text(
                text = InvoicePdfHelper.COMPANY_URL,
                color = CorporateRoyalBlue,
                fontSize = 9.4.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PaymentOptionPill(label: String, modifier: Modifier = Modifier) {
    Surface(
        color = InvWhite,
        border = BorderStroke(1.dp, CorporateIndigo),
        shape = RoundedCornerShape(4.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = CorporateIndigoLabel,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            lineHeight = 11.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun UnifiedItemTable(item: TransactionItem) {
    val colWidths = listOf(80.dp, 180.dp, 72.dp, 72.dp, 64.dp, 92.dp, 80.dp) // Total = 640.dp
    Column(
        modifier = Modifier
            .width(640.dp)
            .border(1.dp, InvBorder)
    ) {
        // Solid Royal Blue -> Indigo -> Purple gradient header with white bold text
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(
                    Brush.horizontalGradient(
                        listOf(CorporateRoyalBlue, CorporateIndigo, CorporatePurple)
                    )
                )
        ) {
            TableCell("Type of\nService", colWidths[0], header = true)
            TableCell("Plan Name", colWidths[1], header = true)
            TableCell("Duration", colWidths[2], header = true)
            TableCell("Plan Rate\n(₹)", colWidths[3], header = true)
            TableCell("Discount\n(₹)", colWidths[4], header = true)
            TableCell("Extra GST", colWidths[5], header = true)
            TableCell("Total Amount\n(₹)", colWidths[6], header = true, showEndBorder = false)
        }
        HorizontalDivider(color = InvBorder, thickness = 1.dp)
        // Body row with 2-line Plan Name + Subtitle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(InvWhite)
        ) {
            TableCell(item.displayServiceType, colWidths[0])
            Row(
                modifier = Modifier
                    .width(colWidths[1])
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = InvoicePdfHelper.planPrimaryTitle(item),
                        color = InvSlateDark,
                        fontSize = 9.8.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 12.sp
                    )
                    Text(
                        text = InvoicePdfHelper.planSubtitle(item),
                        color = InvSlateMuted,
                        fontSize = 8.7.sp,
                        lineHeight = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(InvBorder)
                )
            }
            TableCell(item.displayValidity, colWidths[2])
            TableCell(InvoicePdfHelper.formatPlainAmount(item.displayPlanRate), colWidths[3])
            TableCell(InvoicePdfHelper.formatPlainAmount(item.discountAmount.coerceAtLeast(0.0)), colWidths[4])
            Row(
                modifier = Modifier
                    .width(colWidths[5])
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "No Extra GST",
                        color = CorporatePaidText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "₹0.00",
                        color = InvSlateMuted,
                        fontSize = 8.6.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(InvBorder)
                )
            }
            TableCell(
                InvoicePdfHelper.formatPlainAmount(item.amount),
                colWidths[6],
                bold = true,
                textColor = InvSlateDark,
                showEndBorder = false
            )
        }
    }
}

@Composable
private fun RowScope.TableCell(
    text: String,
    width: Dp,
    header: Boolean = false,
    bold: Boolean = false,
    textColor: Color = if (header) Color.White else InvSlateDark,
    showEndBorder: Boolean = true
) {
    Row(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 6.dp, vertical = 9.dp)
        ) {
            Text(
                text = text,
                color = textColor,
                fontSize = if (header) 9.sp else 9.4.sp,
                lineHeight = 12.sp,
                fontWeight = if (header || bold) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center
            )
        }
        if (showEndBorder) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(if (header) Color.White.copy(alpha = 0.25f) else InvBorder)
            )
        }
    }
}

@Composable
private fun SummaryValueBox(
    title: String,
    value: String,
    isFigure: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.border(1.dp, InvBorder)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(CorporateTintHeader)
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            Text(
                text = title,
                color = CorporateRoyalBlue,
                fontSize = 8.6.sp,
                lineHeight = 10.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
        HorizontalDivider(color = InvBorder, thickness = 1.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(InvWhite)
                .padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            Text(
                text = value,
                color = if (isFigure) CorporatePurpleTitle else InvSlateDark,
                fontSize = if (isFigure) 15.sp else 9.8.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                softWrap = true
            )
        }
    }
}

@Composable
private fun PaymentStatusStripBox(item: TransactionItem, modifier: Modifier = Modifier) {
    Surface(
        color = InvCardBg,
        border = BorderStroke(1.dp, InvBorderLight),
        shape = RoundedCornerShape(4.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val statusHeadline = if (item.isPaid) {
                "Payment Status: PAID  •  Final All-Inclusive Price (No Extra GST)"
            } else {
                "Payment Status: ${item.status.uppercase(Locale.ROOT)}  •  Final All-Inclusive Price (No Extra GST)"
            }
            Text(
                text = statusHeadline,
                color = CorporatePurpleTitle,
                fontSize = 8.7.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 11.sp
            )
            Text(
                text = "Bank UTR: ${item.displayRefId}  •  Mode: ${item.displayGatewayMode}",
                color = InvSlateMuted,
                fontSize = 8.1.sp,
                lineHeight = 10.5.sp
            )
        }
    }
}

@Composable
private fun UnifiedSignatureAndStampCard(
    stampStatus: String,
    isPaid: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = InvWhite,
        border = BorderStroke(1.dp, InvBorderLight),
        shape = RoundedCornerShape(4.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InvoiceRoshanSignature(
                    modifier = Modifier
                        .weight(1f)
                        .height(62.dp)
                        .padding(end = 6.dp)
                )
                InvoiceCorporateRoundStamp(
                    statusLabel = stampStatus,
                    isPaid = isPaid,
                    modifier = Modifier.size(76.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            HorizontalDivider(color = InvBorder, thickness = 0.9.dp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Authorised Signatory",
                color = InvSlateDark,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "OneClick Internet Broadband Services",
                color = InvSlateMuted,
                fontSize = 7.7.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}
