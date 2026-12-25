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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
private val InvBorder = Color(0xFF475569)
private val InvBorderLight = Color(0xFFCBD5E1)
private val InvPaidBg = Color(0xFFECFDF5)
private val InvPaidBorder = Color(0xFF10B981)
private val InvPendingBg = Color(0xFFFFFBEB)
private val InvPendingText = Color(0xFFB45309)
private val InvPendingBorder = Color(0xFFF59E0B)
private val InvFailedBg = Color(0xFFFEF2F2)
private val InvFailedText = Color(0xFFB91C1C)
private val InvFailedBorder = Color(0xFFEF4444)
private val WhatsAppGreen = Color(0xFF16A34A)

@Composable
fun InvoicePreviewDialog(
    item: TransactionItem,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dateStr = remember(item) { InvoicePdfHelper.formatDate(item) }
    val startDate = remember(item) { InvoicePdfHelper.resolveServiceStartDate(item) }
    val endDate = remember(item) { InvoicePdfHelper.resolveServiceEndDate(item) }
    val amountStr = remember(item) { InvoicePdfHelper.formatInr(item.amount) }
    val amountWords = remember(item) { InvoicePdfHelper.amountInWords(item.amount) }
    val stampStatus = remember(item) { InvoicePdfHelper.resolveStampStatusText(item) }

    val statusText = if (item.isPaid) "PAID" else item.status.uppercase(Locale.ROOT)
    val isFailed = statusText.contains("FAIL") || statusText.contains("CANCEL")
    val statusBg = when {
        item.isPaid -> InvPaidBg
        isFailed -> InvFailedBg
        else -> InvPendingBg
    }
    val statusColor = when {
        item.isPaid -> CorporatePaidText
        isFailed -> InvFailedText
        else -> InvPendingText
    }
    val statusBorder = when {
        item.isPaid -> InvPaidBorder
        isFailed -> InvFailedBorder
        else -> InvPendingBorder
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler { onDismiss() }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .padding(horizontal = 10.dp, vertical = 16.dp),
            shape = RoundedCornerShape(16.dp),
            color = InvWhite,
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Top Royal Blue -> Purple accent stripe
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(Brush.horizontalGradient(listOf(CorporateRoyalBlue, CorporatePurpleBright)))
                )

                // Dialog toolbar with top-left Back button and 48dp Close target
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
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
                            borderColor = InvBorderLight,
                            contentColor = InvSlateDark
                        )
                        Text(
                            text = "Official A4 Invoice Preview",
                            color = InvSlateSubtle,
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
                            contentDescription = "Close invoice preview",
                            tint = InvSlateDark
                        )
                    }
                }

                // Scrollable Unified Corporate A4 Document Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Top Corporate Header & Wave Banner
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val wide = maxWidth >= 500.dp
                        if (wide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CorporateBrandBlock(modifier = Modifier.weight(1f))
                                Spacer(modifier = Modifier.width(12.dp))
                                InvoiceHeaderWaveBanner(
                                    modifier = Modifier
                                        .width(180.dp)
                                        .height(64.dp)
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CorporateBrandBlock(modifier = Modifier.fillMaxWidth())
                                InvoiceHeaderWaveBanner(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = InvBorderLight, thickness = 1.dp)

                    // Centered Title + Compact Status & Test Pills
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "OFFICIAL INVOICE / PAYMENT RECEIPT",
                            color = CorporatePurple,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp,
                            textAlign = TextAlign.Center
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.isTestPayment) {
                                Surface(
                                    color = CorporateTintIndigo,
                                    border = BorderStroke(1.dp, CorporateRoyalBlue),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("invoice_test_payment_badge")
                                ) {
                                    Text(
                                        text = "TEST PAYMENT",
                                        color = CorporateRoyalBlue,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Surface(
                                color = statusBg,
                                border = BorderStroke(1.dp, statusBorder),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = statusText,
                                    color = statusColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    // 2. Structured 2-Column Bordered Grid (Zero Text Overflow)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, InvBorder, RoundedCornerShape(2.dp))
                    ) {
                        val sideBySide = maxWidth >= 480.dp
                        if (sideBySide) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                            ) {
                                LeftInvoiceDetailsBox(
                                    item = item,
                                    dateStr = dateStr,
                                    startDate = startDate,
                                    endDate = endDate,
                                    modifier = Modifier.weight(1f)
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
                                    dateStr = dateStr,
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

                    // 3. Middle Payment Strip (Stylized Wi-Fi Graphic + Accepted Payment Options)
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val wide = maxWidth >= 480.dp
                        if (wide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                InvoiceMiddleWifiGraphic(
                                    modifier = Modifier
                                        .width(196.dp)
                                        .height(92.dp)
                                )
                                AcceptedPaymentOptionsPanel(modifier = Modifier.weight(1f))
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                InvoiceMiddleWifiGraphic(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(82.dp)
                                )
                                AcceptedPaymentOptionsPanel(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }

                    // 4. Bordered 7-Column Item Table (Horizontally scrollable on narrow phones)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val showHint = maxWidth < 620.dp
                            if (showHint) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "ITEMIZED BILL SUMMARY",
                                        color = CorporateRoyalBlue,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Scroll table →",
                                        color = InvSlateSubtle,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Medium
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

                    // 5. Bottom Summary Row (No Word Splitting) + Round Stamp + Signatory
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val wide = maxWidth >= 520.dp
                        if (wide) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SummaryValueBox(
                                    title = "Total Invoice Value\n(In Figures)",
                                    value = amountStr,
                                    isFigure = true,
                                    modifier = Modifier
                                        .width(120.dp)
                                        .fillMaxHeight()
                                )
                                SummaryValueBox(
                                    title = "Total Invoice Value\n(In Words)",
                                    value = amountWords,
                                    isFigure = false,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                InvoiceCorporateRoundStamp(
                                    statusLabel = stampStatus,
                                    isPaid = item.isPaid,
                                    modifier = Modifier.size(80.dp)
                                )
                                SignatoryBox(
                                    modifier = Modifier
                                        .width(136.dp)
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
                                            .width(114.dp)
                                            .fillMaxHeight()
                                    )
                                    SummaryValueBox(
                                        title = "Total Invoice Value\n(In Words)",
                                        value = amountWords,
                                        isFigure = false,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    InvoiceCorporateRoundStamp(
                                        statusLabel = stampStatus,
                                        isPaid = item.isPaid,
                                        modifier = Modifier.size(82.dp)
                                    )
                                    SignatoryBox(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            }
                        }
                    }

                    // Payment confirmation & terms box
                    Surface(
                        color = InvCardBg,
                        border = BorderStroke(1.dp, InvBorderLight),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "PAYMENT CONFIRMATION & TERMS",
                                color = CorporateRoyalBlue,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val confirmLine = if (item.isPaid) {
                                "• Received $amountStr via ${item.displayGatewayMode} (Bank UTR / Ref: ${item.displayRefId}). Track ID: ${item.displayTrackId}."
                            } else {
                                "• Status: ${item.status} • Payable: $amountStr via ${item.displayGatewayMode}. Track ID: ${item.displayTrackId}."
                            }
                            Text(text = confirmLine, color = InvSlateMuted, fontSize = 9.sp, lineHeight = 12.sp)
                            Text(
                                text = "• All OneClick Internet broadband plans carry No Extra GST (₹0.00). Keep this receipt for service & support reference.",
                                color = InvSlateMuted,
                                fontSize = 9.sp,
                                lineHeight = 12.sp
                            )
                            Text(
                                text = "• 100% issued by OneClick Internet Broadband Services • Kalyan East, Maharashtra - 421306 • Helpline: +91 7208749934.",
                                color = InvSlateMuted,
                                fontSize = 9.sp,
                                lineHeight = 12.sp
                            )
                        }
                    }

                    // Computer-generated notice + full-width deep blue-purple footer bar
                    Text(
                        text = "This is a computer-generated official invoice from OneClick Internet Broadband Services.",
                        color = InvSlateSubtle,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(CorporateRoyalBlue, CorporateIndigo, CorporatePurple)
                                )
                            )
                            .padding(horizontal = 10.dp, vertical = 9.dp),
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
                            color = Color(0xFFBFDBFE),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Bottom 1-Tap Actions: Print A4 Invoice, Download PDF, WhatsApp
                Surface(color = InvCardBg, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { InvoicePdfHelper.printInvoicePdf(context, item) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, InvBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = InvWhite,
                                contentColor = InvSlateDark
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.05f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("invoice_print_button")
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Print A4 Invoice", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                InvoicePdfHelper.generateInvoicePdf(context, item).fold(
                                    onSuccess = { file ->
                                        InvoicePdfHelper.downloadPdfToDevice(context, file).fold(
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
                                containerColor = CorporateRoyalBlue,
                                contentColor = InvWhite
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("invoice_download_pdf_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Download PDF", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }

                        Button(
                            onClick = { InvoicePdfHelper.shareInvoiceOnWhatsApp(context, item) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WhatsAppGreen,
                                contentColor = InvWhite
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("invoice_whatsapp_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("WhatsApp", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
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
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = InvoicePdfHelper.COMPANY_NAME,
                color = CorporateRoyalBlue,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 15.sp
            )
            Text(
                text = "Kalyan East, Maharashtra - 421306 • Support: +91 7208749934",
                color = InvSlateMuted,
                fontSize = 9.5.sp,
                lineHeight = 12.sp
            )
            Text(
                text = "Web: oneclickinternetbroadbandservices.com",
                color = CorporateIndigo,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun LeftInvoiceDetailsBox(
    item: TransactionItem,
    dateStr: String,
    startDate: String,
    endDate: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        GridKvRow("Nature of Service", "Broadband Internet / IPTV Services", boldValue = false)
        GridKvRow("Invoice Number", item.displayInvoiceNo, boldValue = true)
        GridKvRow("Invoice Date", dateStr, boldValue = false)
        GridKvRow("Customer User ID", item.userId.ifBlank { "-" }, boldValue = true)
        GridKvRow("Track ID", item.displayTrackId, boldValue = true)
        GridKvRow("Bank UTR No.", item.displayRefId, boldValue = true)
        GridKvRow("Gateway Mode", item.displayGatewayMode, boldValue = true)
        HorizontalDivider(
            color = InvBorderLight,
            thickness = 0.8.dp,
            modifier = Modifier.padding(vertical = 3.dp)
        )
        GridKvRow("Service Start Date", startDate, boldValue = true)
        GridKvRow("Service End Date", endDate, boldValue = true)
    }
}

@Composable
private fun RightPartyBoxes(item: TransactionItem, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CorporateTintIndigo)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "BILLED TO",
                color = CorporateRoyalBlue,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        HorizontalDivider(color = InvBorder, thickness = 1.dp)
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.5.dp)
        ) {
            GridKvRow("Customer Name", item.customerName.ifBlank { "Customer" }, boldValue = true)
            GridKvRow("Address", item.displayAddressWithoutPin, boldValue = false)
            GridKvRow("Pin Code", item.displayPinCode, boldValue = true)
            GridKvRow("Mobile Number", item.mobileNumber.ifBlank { "-" }, boldValue = false)
            GridKvRow("Email", item.customerEmail.ifBlank { "Not Provided" }, boldValue = false)
            GridKvRow(
                "Provider",
                "OneClick Internet Broadband Services",
                boldValue = true,
                valueColor = CorporateRoyalBlue
            )
        }

        HorizontalDivider(color = InvBorder, thickness = 1.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CorporateTintIndigo)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "INSTALLED / DELIVERED AT",
                color = CorporateRoyalBlue,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        HorizontalDivider(color = InvBorder, thickness = 1.dp)
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.5.dp)
        ) {
            GridKvRow("Customer Name", item.customerName.ifBlank { "Customer" }, boldValue = true)
            GridKvRow("Address", item.displayAddressWithoutPin, boldValue = false)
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
    valueColor: Color = InvSlateDark
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            color = InvSlateSubtle,
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            modifier = Modifier.width(96.dp)
        )
        Text(
            text = ": ",
            color = InvSlateSubtle,
            fontSize = 9.5.sp,
            lineHeight = 12.sp
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 9.5.sp,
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
            color = CorporateRoyalBlue,
            fontSize = 10.sp,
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
            text = "Pay online, renew plans, or verify receipts anytime via our official portal:",
            color = InvSlateMuted,
            fontSize = 9.sp,
            lineHeight = 12.sp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            InvoiceGlobeIcon(modifier = Modifier.size(15.dp))
            Text(
                text = InvoicePdfHelper.COMPANY_URL,
                color = CorporateBlueMid,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PaymentOptionPill(label: String, modifier: Modifier = Modifier) {
    Surface(
        color = CorporateTintPurple,
        border = BorderStroke(1.dp, CorporateRoyalBlue),
        shape = RoundedCornerShape(4.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = CorporateIndigo,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            lineHeight = 11.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun UnifiedItemTable(item: TransactionItem) {
    val colWidths = listOf(84.dp, 166.dp, 74.dp, 76.dp, 68.dp, 92.dp, 80.dp) // Total = 640.dp
    Column(
        modifier = Modifier
            .width(640.dp)
            .border(1.dp, InvBorder)
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(CorporateTintIndigo)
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
        // Data Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(InvWhite)
        ) {
            TableCell(item.displayServiceType, colWidths[0])
            TableCell(item.displayDescription, colWidths[1], alignLeft = true, bold = true)
            TableCell(item.displayValidity, colWidths[2])
            TableCell(InvoicePdfHelper.formatPlainAmount(item.displayPlanRate), colWidths[3])
            TableCell(InvoicePdfHelper.formatPlainAmount(item.discountAmount.coerceAtLeast(0.0)), colWidths[4])
            TableCell("No Extra GST\n₹0.00", colWidths[5], bold = true, textColor = CorporatePaidText)
            TableCell(
                InvoicePdfHelper.formatPlainAmount(item.amount),
                colWidths[6],
                bold = true,
                textColor = CorporateRoyalBlue,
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
    alignLeft: Boolean = false,
    bold: Boolean = false,
    textColor: Color = if (header) CorporateRoyalBlue else InvSlateDark,
    showEndBorder: Boolean = true
) {
    Row(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
    ) {
        Box(
            contentAlignment = if (alignLeft) Alignment.CenterStart else Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Text(
                text = text,
                color = textColor,
                fontSize = if (header) 9.sp else 9.5.sp,
                lineHeight = 12.sp,
                fontWeight = if (header || bold) FontWeight.Bold else FontWeight.Normal,
                textAlign = if (alignLeft) TextAlign.Start else TextAlign.Center
            )
        }
        if (showEndBorder) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(InvBorder)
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
    Column(
        modifier = modifier.border(1.dp, InvBorder)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(CorporateTintPurple)
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            Text(
                text = title,
                color = CorporateRoyalBlue,
                fontSize = 8.5.sp,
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
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Text(
                text = value,
                color = if (isFigure) CorporateRoyalBlue else InvSlateDark,
                fontSize = if (isFigure) 14.sp else 9.8.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                softWrap = true
            )
        }
    }
}

@Composable
private fun SignatoryBox(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(InvCardBg)
            .border(1.dp, InvBorder)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "For OneClick Internet\nBroadband Services",
            color = CorporateRoyalBlue,
            fontSize = 8.5.sp,
            lineHeight = 10.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(18.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.8f)
                    .height(1.dp)
                    .background(InvBorder)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "Authorised Signatory",
                color = InvSlateDark,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
    }
}
