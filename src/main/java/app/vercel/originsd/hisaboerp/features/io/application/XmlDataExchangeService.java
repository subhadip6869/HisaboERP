package app.vercel.originsd.hisaboerp.features.io.application;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockGroup;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry.MovementType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;
import java.io.OutputStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Versatile streaming StAX XML parser and generator for Master.xml, DayBook.xml,
 * Inventory Masters, and combined Tally ERP 9 / TallyPrime (1.x - 5.x) / HisaboERP XML exports.
 */
public final class XmlDataExchangeService {

    private static final DateTimeFormatter XML_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter ALT_DATE_FMT = new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d-MMM-yyyy")
            .toFormatter(Locale.ENGLISH);
    private static final Pattern NUMERIC_CHAR_REF = Pattern.compile("&#(x?[0-9a-fA-F]+);");
    private static final Pattern LEADING_NUMBER = Pattern.compile("[-+]?\\d+(?:,\\d+)*(?:\\.\\d+)?");

    private static final Map<String, String> TALLY_GROUP_ALIASES = Map.of(
            "bank occ a/c", "Bank OD A/c",
            "expenses (direct)", "Direct Expenses",
            "expenses (indirect)", "Indirect Expenses",
            "income (direct)", "Direct Incomes",
            "income (indirect)", "Indirect Incomes",
            "retained earnings", "Reserves & Surplus"
    );

    public record ImportSummary(int importedCount, int skippedCount, List<String> logs) {
    }

    private record ParsedGroup(String name, String parentName) {
    }

    private record ParsedLedger(String name, String parentGroup, String openingBalance, String gstin, String stateCode) {
    }

    private record ParsedUnit(String symbol, String formalName, String uqcCode, int decimalPlaces) {
    }

    private record ParsedStockGroup(String name, String parentName) {
    }

    private record ParsedStockItem(
            String name,
            String stockGroup,
            String baseUnit,
            String hsnCode,
            String taxability,
            String gstRate,
            String openingQty,
            String openingRate,
            String openingValue
    ) {
    }

    private record ParsedLedgerLeg(String ledgerName, DrCr side, BigDecimal amount) {
    }

    private record ParsedInventoryLeg(
            String itemName,
            BigDecimal qty,
            BigDecimal rate,
            BigDecimal discountPercent,
            BigDecimal amount
    ) {
    }

    private record ParsedVoucher(
            String vchType,
            String dateStr,
            String effectiveDateStr,
            String vchNo,
            String reference,
            String referenceDateStr,
            String partyLedgerName,
            String narration,
            String placeOfSupply,
            boolean cancelled,
            boolean optional,
            List<ParsedLedgerLeg> topLevelLedgerLegs,
            List<ParsedLedgerLeg> nestedAllocationLedgerLegs,
            List<ParsedInventoryLeg> inventoryLegs
    ) {
    }

    private XmlDataExchangeService() {
    }

    public static void exportMastersXml(
            List<AccountGroup> groups,
            List<Ledger> ledgers,
            Path targetXml
    ) {
        try {
            if (targetXml.getParent() != null) {
                Files.createDirectories(targetXml.getParent());
            }
            XMLOutputFactory factory = XMLOutputFactory.newInstance();
            try (OutputStream out = Files.newOutputStream(targetXml)) {
                XMLStreamWriter w = factory.createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
                w.writeStartDocument("UTF-8", "1.0");
                w.writeStartElement("ENVELOPE");
                writeEnvelopeHeader(w, "All Masters");
                w.writeStartElement("BODY");
                w.writeStartElement("IMPORTDATA");
                w.writeStartElement("REQUESTDATA");

                for (AccountGroup g : groups) {
                    if (g.primary()) {
                        continue;
                    }
                    w.writeStartElement("TALLYMESSAGE");
                    w.writeStartElement("GROUP");
                    w.writeAttribute("NAME", g.name());
                    writeSimpleElement(w, "NAME", g.name());
                    if (g.parentId() != null) {
                        String parentName = groups.stream()
                                .filter(p -> p.id() == g.parentId())
                                .map(AccountGroup::name)
                                .findFirst().orElse("Primary");
                        writeSimpleElement(w, "PARENT", parentName);
                    }
                    w.writeEndElement();
                    w.writeEndElement();
                }

                for (Ledger l : ledgers) {
                    w.writeStartElement("TALLYMESSAGE");
                    w.writeStartElement("LEDGER");
                    w.writeAttribute("NAME", l.name());
                    writeSimpleElement(w, "NAME", l.name());
                    writeSimpleElement(w, "PARENT", l.groupName());
                    BigDecimal signedOb = l.openingBalanceType() == DrCr.DR
                            ? l.openingBalance().negate()
                            : l.openingBalance();
                    writeSimpleElement(w, "OPENINGBALANCE", MoneyUtils.scaleDisplay(signedOb).toPlainString());
                    if (l.gstin() != null && !l.gstin().isBlank()) {
                        writeSimpleElement(w, "PARTYGSTIN", l.gstin());
                    }
                    w.writeEndElement();
                    w.writeEndElement();
                }

                w.writeEndElement();
                w.writeEndElement();
                w.writeEndElement();
                w.writeEndElement();
                w.writeEndDocument();
                w.flush();
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to export Master.xml to " + targetXml + ": " + e.getMessage(), e);
        }
    }

    public static void exportDayBookXml(List<Voucher> vouchers, Path targetXml) {
        try {
            if (targetXml.getParent() != null) {
                Files.createDirectories(targetXml.getParent());
            }
            XMLOutputFactory factory = XMLOutputFactory.newInstance();
            try (OutputStream out = Files.newOutputStream(targetXml)) {
                XMLStreamWriter w = factory.createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
                w.writeStartDocument("UTF-8", "1.0");
                w.writeStartElement("ENVELOPE");
                writeEnvelopeHeader(w, "Vouchers");
                w.writeStartElement("BODY");
                w.writeStartElement("IMPORTDATA");
                w.writeStartElement("REQUESTDATA");

                for (Voucher v : vouchers) {
                    if (v.status() == VoucherStatus.CANCELLED) {
                        continue;
                    }
                    w.writeStartElement("TALLYMESSAGE");
                    w.writeStartElement("VOUCHER");
                    w.writeAttribute("VCHTYPE", v.voucherTypeCode().getDisplayName());
                    writeSimpleElement(w, "DATE", v.voucherDate().format(XML_DATE_FMT));
                    writeSimpleElement(w, "VOUCHERTYPENAME", v.voucherTypeCode().getDisplayName());
                    writeSimpleElement(w, "VOUCHERNUMBER", v.voucherNumber());
                    if (v.narration() != null && !v.narration().isBlank()) {
                        writeSimpleElement(w, "NARRATION", v.narration());
                    }
                    for (VoucherEntry e : v.entries()) {
                        w.writeStartElement("ALLLEDGERENTRIES.LIST");
                        writeSimpleElement(w, "LEDGERNAME", e.ledgerName());
                        boolean isDeemedPositive = e.entryType() == DrCr.DR;
                        writeSimpleElement(w, "ISDEEMEDPOSITIVE", isDeemedPositive ? "Yes" : "No");
                        BigDecimal signedAmt = isDeemedPositive ? e.amount().negate() : e.amount();
                        writeSimpleElement(w, "AMOUNT", MoneyUtils.scaleDisplay(signedAmt).toPlainString());
                        w.writeEndElement();
                    }
                    w.writeEndElement();
                    w.writeEndElement();
                }

                w.writeEndElement();
                w.writeEndElement();
                w.writeEndElement();
                w.writeEndElement();
                w.writeEndDocument();
                w.flush();
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to export DayBook.xml to " + targetXml + ": " + e.getMessage(), e);
        }
    }

    public static ImportSummary importMastersXml(Path sourceXml, AccountMasterService accountService) {
        return importMastersXml(sourceXml, accountService, null);
    }

    public static ImportSummary importMastersXml(
            Path sourceXml,
            AccountMasterService accountService,
            InventoryMasterService inventoryService
    ) {
        try {
            String xml = readSanitizedXml(sourceXml);
            ParsedXmlBundle bundle = parseXmlBundle(xml);
            List<String> logs = new ArrayList<>();
            int imported = 0;
            int skipped = 0;

            ImportSummary masterSummary = applyMasters(bundle, accountService, inventoryService);
            imported += masterSummary.importedCount();
            skipped += masterSummary.skippedCount();
            logs.addAll(masterSummary.logs());
            return new ImportSummary(imported, skipped, logs);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to import Master.xml from " + sourceXml + ": " + e.getMessage(), e);
        }
    }

    public static ImportSummary importDayBookXml(
            Path sourceXml,
            AccountMasterService accountService,
            VoucherService voucherService
    ) {
        return importDayBookXml(sourceXml, accountService, null, voucherService);
    }

    public static ImportSummary importDayBookXml(
            Path sourceXml,
            AccountMasterService accountService,
            InventoryMasterService inventoryService,
            VoucherService voucherService
    ) {
        try {
            String xml = readSanitizedXml(sourceXml);
            ParsedXmlBundle bundle = parseXmlBundle(xml);
            return applyVouchers(bundle, accountService, inventoryService, voucherService);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to import DayBook.xml from " + sourceXml + ": " + e.getMessage(), e);
        }
    }

    /**
     * Universal auto-detecting XML importer: imports any Account Groups, Ledgers, Units,
     * Stock Groups, Stock Items, and Vouchers present in the file in dependency order.
     */
    public static ImportSummary importAutoXml(
            Path sourceXml,
            AccountMasterService accountService,
            InventoryMasterService inventoryService,
            VoucherService voucherService
    ) {
        try {
            String xml = readSanitizedXml(sourceXml);
            ParsedXmlBundle bundle = parseXmlBundle(xml);
            List<String> logs = new ArrayList<>();
            int imported = 0;
            int skipped = 0;

            if (bundle.hasMasters() && accountService != null) {
                ImportSummary m = applyMasters(bundle, accountService, inventoryService);
                imported += m.importedCount();
                skipped += m.skippedCount();
                logs.addAll(m.logs());
            }
            if (!bundle.vouchers().isEmpty() && accountService != null && voucherService != null) {
                ImportSummary v = applyVouchers(bundle, accountService, inventoryService, voucherService);
                imported += v.importedCount();
                skipped += v.skippedCount();
                logs.addAll(v.logs());
            }
            if (!bundle.hasMasters() && bundle.vouchers().isEmpty()) {
                logs.add("No Groups, Ledgers, Stock Items, or Vouchers found in XML file.");
            }
            return new ImportSummary(imported, skipped, logs);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to import XML from " + sourceXml + ": " + e.getMessage(), e);
        }
    }

    private record ParsedXmlBundle(
            List<ParsedGroup> groups,
            List<ParsedLedger> ledgers,
            List<ParsedUnit> units,
            List<ParsedStockGroup> stockGroups,
            List<ParsedStockItem> stockItems,
            List<ParsedVoucher> vouchers
    ) {
        boolean hasMasters() {
            return !groups.isEmpty() || !ledgers.isEmpty() || !units.isEmpty()
                    || !stockGroups.isEmpty() || !stockItems.isEmpty();
        }
    }

    private static ParsedXmlBundle parseXmlBundle(String sanitizedXml) throws Exception {
        List<ParsedGroup> groups = new ArrayList<>();
        List<ParsedLedger> ledgers = new ArrayList<>();
        List<ParsedUnit> units = new ArrayList<>();
        List<ParsedStockGroup> stockGroups = new ArrayList<>();
        List<ParsedStockItem> stockItems = new ArrayList<>();
        List<ParsedVoucher> vouchers = new ArrayList<>();

        XMLInputFactory factory = secureInputFactory();
        XMLStreamReader r = factory.createXMLStreamReader(new StringReader(sanitizedXml));
        try {
            enum Mode {NONE, GROUP, LEDGER, UNIT, STOCKGROUP, STOCKITEM, VOUCHER}
            Mode mode = Mode.NONE;
            int entityDepth = 0;
            String currentTag = null;
            StringBuilder textBuf = new StringBuilder();

            // Group / StockGroup state
            String itemName = null;
            String itemParent = null;

            // Ledger state
            String openingBalance = null;
            String gstin = null;
            String stateCode = null;
            boolean inGstRegDetails = false;
            boolean inMailingDetails = false;

            // Unit state
            String formalName = null;
            String uqcCode = null;
            int decimalPlaces = 0;

            // StockItem state
            String baseUnit = null;
            String hsnCode = null;
            String taxability = null;
            String gstRate = null;
            String openingQty = null;
            String openingRate = null;
            String openingValue = null;
            boolean inHsnDetails = false;
            boolean inGstDetails = false;

            // Voucher state
            String vchType = null;
            String vchDateStr = null;
            String vchEffDateStr = null;
            String vchNo = null;
            String vchRef = null;
            String vchRefDateStr = null;
            String vchParty = null;
            String vchNarration = null;
            String vchPlaceOfSupply = null;
            boolean vchCancelled = false;
            boolean vchOptional = false;

            boolean inTopLedgerEntry = false;
            boolean inInventoryEntry = false;
            boolean inNestedAcctAlloc = false;
            List<ParsedLedgerLeg> topLedgerLegs = null;
            List<ParsedLedgerLeg> nestedLedgerLegs = null;
            List<ParsedInventoryLeg> invLegs = null;

            String legLedger = null;
            String legPositive = null;
            String legAmount = null;

            String invName = null;
            String invQty = null;
            String invRate = null;
            String invDiscount = null;
            String invAmount = null;

            while (r.hasNext()) {
                int event = r.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    String local = r.getLocalName();
                    if (mode == Mode.NONE) {
                        if ("GROUP".equalsIgnoreCase(local)) {
                            mode = Mode.GROUP;
                            entityDepth = 0;
                            itemName = trimToNull(r.getAttributeValue(null, "NAME"));
                            itemParent = null;
                        } else if ("LEDGER".equalsIgnoreCase(local)) {
                            mode = Mode.LEDGER;
                            entityDepth = 0;
                            itemName = trimToNull(r.getAttributeValue(null, "NAME"));
                            itemParent = null;
                            openingBalance = "0";
                            gstin = null;
                            stateCode = null;
                            inGstRegDetails = false;
                            inMailingDetails = false;
                        } else if ("UNIT".equalsIgnoreCase(local)) {
                            mode = Mode.UNIT;
                            entityDepth = 0;
                            itemName = trimToNull(r.getAttributeValue(null, "NAME"));
                            formalName = null;
                            uqcCode = null;
                            decimalPlaces = 0;
                        } else if ("STOCKGROUP".equalsIgnoreCase(local)) {
                            mode = Mode.STOCKGROUP;
                            entityDepth = 0;
                            itemName = trimToNull(r.getAttributeValue(null, "NAME"));
                            itemParent = null;
                        } else if ("STOCKITEM".equalsIgnoreCase(local)) {
                            mode = Mode.STOCKITEM;
                            entityDepth = 0;
                            itemName = trimToNull(r.getAttributeValue(null, "NAME"));
                            itemParent = null;
                            baseUnit = null;
                            hsnCode = null;
                            taxability = null;
                            gstRate = "0";
                            openingQty = "0";
                            openingRate = "0";
                            openingValue = "0";
                            inHsnDetails = false;
                            inGstDetails = false;
                        } else if ("VOUCHER".equalsIgnoreCase(local)) {
                            mode = Mode.VOUCHER;
                            entityDepth = 0;
                            vchType = trimToNull(r.getAttributeValue(null, "VCHTYPE"));
                            vchDateStr = null;
                            vchEffDateStr = null;
                            vchNo = null;
                            vchRef = null;
                            vchRefDateStr = null;
                            vchParty = null;
                            vchNarration = null;
                            vchPlaceOfSupply = null;
                            vchCancelled = false;
                            vchOptional = false;
                            inTopLedgerEntry = false;
                            inInventoryEntry = false;
                            inNestedAcctAlloc = false;
                            topLedgerLegs = new ArrayList<>();
                            nestedLedgerLegs = new ArrayList<>();
                            invLegs = new ArrayList<>();
                        }
                        currentTag = null;
                    } else {
                        entityDepth++;
                        currentTag = local;
                        textBuf.setLength(0);
                        if (mode == Mode.LEDGER) {
                            if ("LEDGSTREGDETAILS.LIST".equalsIgnoreCase(local)) inGstRegDetails = true;
                            else if ("LEDMAILINGDETAILS.LIST".equalsIgnoreCase(local)) inMailingDetails = true;
                        } else if (mode == Mode.STOCKITEM) {
                            if ("HSNDETAILS.LIST".equalsIgnoreCase(local)) inHsnDetails = true;
                            else if ("GSTDETAILS.LIST".equalsIgnoreCase(local)) inGstDetails = true;
                        } else if (mode == Mode.VOUCHER) {
                            if (isLedgerEntryListTag(local)) {
                                inTopLedgerEntry = true;
                                legLedger = null;
                                legPositive = "Yes";
                                legAmount = "0";
                            } else if (isInventoryEntryListTag(local)) {
                                inInventoryEntry = true;
                                invName = null;
                                invQty = "0";
                                invRate = "0";
                                invDiscount = "0";
                                invAmount = "0";
                            } else if (inInventoryEntry && "ACCOUNTINGALLOCATIONS.LIST".equalsIgnoreCase(local)) {
                                inNestedAcctAlloc = true;
                                legLedger = null;
                                legPositive = "Yes";
                                legAmount = "0";
                            }
                        }
                    }
                } else if ((event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA)
                        && mode != Mode.NONE && currentTag != null) {
                    textBuf.append(r.getText());
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    String endTag = r.getLocalName();
                    if (mode == Mode.NONE) {
                        continue;
                    }
                    String value = trimToNull(textBuf.toString());

                    switch (mode) {
                        case GROUP -> {
                            if (entityDepth == 0 && "GROUP".equalsIgnoreCase(endTag)) {
                                mode = Mode.NONE;
                                if (itemName != null) groups.add(new ParsedGroup(itemName, itemParent));
                            } else {
                                if (value != null) {
                                    if ("NAME".equalsIgnoreCase(endTag) && itemName == null) itemName = value;
                                    else if (entityDepth == 1 && "PARENT".equalsIgnoreCase(endTag)) itemParent = value;
                                }
                                entityDepth = Math.max(0, entityDepth - 1);
                            }
                        }
                        case LEDGER -> {
                            if (entityDepth == 0 && "LEDGER".equalsIgnoreCase(endTag)) {
                                mode = Mode.NONE;
                                if (itemName != null) {
                                    ledgers.add(new ParsedLedger(itemName, itemParent, openingBalance, gstin, stateCode));
                                }
                            } else {
                                if ("LEDGSTREGDETAILS.LIST".equalsIgnoreCase(endTag)) inGstRegDetails = false;
                                else if ("LEDMAILINGDETAILS.LIST".equalsIgnoreCase(endTag)) inMailingDetails = false;
                                if (value != null) {
                                    if ("NAME".equalsIgnoreCase(endTag) && itemName == null) itemName = value;
                                    else if (entityDepth == 1 && "PARENT".equalsIgnoreCase(endTag)) itemParent = value;
                                    else if (entityDepth == 1 && "OPENINGBALANCE".equalsIgnoreCase(endTag)) openingBalance = value;
                                    else if ((entityDepth == 1 || inGstRegDetails)
                                            && ("PARTYGSTIN".equalsIgnoreCase(endTag) || "GSTIN".equalsIgnoreCase(endTag))
                                            && gstin == null) {
                                        gstin = value;
                                    } else if (entityDepth == 1 && "STATECODE".equalsIgnoreCase(endTag)) {
                                        stateCode = value;
                                    } else if ((entityDepth == 1 || inMailingDetails || inGstRegDetails)
                                            && ("STATENAME".equalsIgnoreCase(endTag) || "STATE".equalsIgnoreCase(endTag))
                                            && stateCode == null) {
                                        stateCode = resolveStateCodeFromName(value);
                                    }
                                }
                                entityDepth = Math.max(0, entityDepth - 1);
                            }
                        }
                        case UNIT -> {
                            if (entityDepth == 0 && "UNIT".equalsIgnoreCase(endTag)) {
                                mode = Mode.NONE;
                                if (itemName != null) {
                                    units.add(new ParsedUnit(itemName, formalName, uqcCode, decimalPlaces));
                                }
                            } else {
                                if (value != null) {
                                    if (("NAME".equalsIgnoreCase(endTag) || "SYMBOL".equalsIgnoreCase(endTag)) && itemName == null) {
                                        itemName = value;
                                    } else if (entityDepth == 1 && "ORIGINALNAME".equalsIgnoreCase(endTag)) {
                                        formalName = value;
                                    } else if (entityDepth == 1 && "GSTREPUOM".equalsIgnoreCase(endTag)) {
                                        uqcCode = extractUqcPrefix(value);
                                    } else if (entityDepth == 1 && "DECIMALPLACES".equalsIgnoreCase(endTag)) {
                                        decimalPlaces = parseLeadingNumber(value).intValue();
                                    }
                                }
                                entityDepth = Math.max(0, entityDepth - 1);
                            }
                        }
                        case STOCKGROUP -> {
                            if (entityDepth == 0 && "STOCKGROUP".equalsIgnoreCase(endTag)) {
                                mode = Mode.NONE;
                                if (itemName != null) stockGroups.add(new ParsedStockGroup(itemName, itemParent));
                            } else {
                                if (value != null) {
                                    if ("NAME".equalsIgnoreCase(endTag) && itemName == null) itemName = value;
                                    else if (entityDepth == 1 && "PARENT".equalsIgnoreCase(endTag)) itemParent = value;
                                }
                                entityDepth = Math.max(0, entityDepth - 1);
                            }
                        }
                        case STOCKITEM -> {
                            if (entityDepth == 0 && "STOCKITEM".equalsIgnoreCase(endTag)) {
                                mode = Mode.NONE;
                                if (itemName != null) {
                                    stockItems.add(new ParsedStockItem(
                                            itemName, itemParent, baseUnit, hsnCode, taxability, gstRate,
                                            openingQty, openingRate, openingValue
                                    ));
                                }
                            } else {
                                if ("HSNDETAILS.LIST".equalsIgnoreCase(endTag)) inHsnDetails = false;
                                else if ("GSTDETAILS.LIST".equalsIgnoreCase(endTag)) inGstDetails = false;
                                if (value != null) {
                                    if ("NAME".equalsIgnoreCase(endTag) && itemName == null) itemName = value;
                                    else if (entityDepth == 1 && "PARENT".equalsIgnoreCase(endTag)) itemParent = value;
                                    else if (entityDepth == 1 && "BASEUNITS".equalsIgnoreCase(endTag)) baseUnit = value;
                                    else if ((entityDepth == 1 || inHsnDetails) && "HSNCODE".equalsIgnoreCase(endTag)) hsnCode = value;
                                    else if ((entityDepth == 1 || inGstDetails) && "TAXABILITY".equalsIgnoreCase(endTag)) taxability = value;
                                    else if (inGstDetails && "GSTRATE".equalsIgnoreCase(endTag)) {
                                        BigDecimal candidate = parseLeadingNumber(value);
                                        if (candidate.signum() > 0) {
                                            // Tally stores CGST/SGST (half) or IGST (full); keep the highest rate seen (IGST)
                                            BigDecimal current = parseLeadingNumber(gstRate);
                                            if (candidate.compareTo(current) > 0) {
                                                gstRate = candidate.toPlainString();
                                            }
                                        }
                                    } else if (entityDepth == 1 && "OPENINGBALANCE".equalsIgnoreCase(endTag)) openingQty = value;
                                    else if (entityDepth == 1 && "OPENINGRATE".equalsIgnoreCase(endTag)) openingRate = value;
                                    else if (entityDepth == 1 && "OPENINGVALUE".equalsIgnoreCase(endTag)) openingValue = value;
                                }
                                entityDepth = Math.max(0, entityDepth - 1);
                            }
                        }
                        case VOUCHER -> {
                            if (entityDepth == 0 && "VOUCHER".equalsIgnoreCase(endTag)) {
                                mode = Mode.NONE;
                                vouchers.add(new ParsedVoucher(
                                        vchType, vchDateStr, vchEffDateStr, vchNo, vchRef, vchRefDateStr,
                                        vchParty, vchNarration, vchPlaceOfSupply, vchCancelled, vchOptional,
                                        topLedgerLegs, nestedLedgerLegs, invLegs
                                ));
                            } else {
                                if (value != null) {
                                    if (inNestedAcctAlloc || inTopLedgerEntry) {
                                        if ("LEDGERNAME".equalsIgnoreCase(endTag)) legLedger = value;
                                        else if ("ISDEEMEDPOSITIVE".equalsIgnoreCase(endTag)) legPositive = value;
                                        else if ("AMOUNT".equalsIgnoreCase(endTag)) legAmount = value;
                                    } else if (inInventoryEntry) {
                                        if ("STOCKITEMNAME".equalsIgnoreCase(endTag)) invName = value;
                                        else if ("ACTUALQTY".equalsIgnoreCase(endTag) && parseLeadingNumber(invQty).signum() == 0) invQty = value;
                                        else if ("BILLEDQTY".equalsIgnoreCase(endTag)) invQty = value;
                                        else if ("RATE".equalsIgnoreCase(endTag)) invRate = value;
                                        else if ("DISCOUNT".equalsIgnoreCase(endTag)) invDiscount = value;
                                        else if ("AMOUNT".equalsIgnoreCase(endTag)) invAmount = value;
                                    } else if (entityDepth == 1) {
                                        if ("DATE".equalsIgnoreCase(endTag)) vchDateStr = value;
                                        else if ("EFFECTIVEDATE".equalsIgnoreCase(endTag)) vchEffDateStr = value;
                                        else if ("VOUCHERTYPENAME".equalsIgnoreCase(endTag)) vchType = value;
                                        else if ("VOUCHERNUMBER".equalsIgnoreCase(endTag)) vchNo = value;
                                        else if ("REFERENCE".equalsIgnoreCase(endTag)) vchRef = value;
                                        else if ("REFERENCEDATE".equalsIgnoreCase(endTag)) vchRefDateStr = value;
                                        else if ("PARTYLEDGERNAME".equalsIgnoreCase(endTag)) vchParty = value;
                                        else if ("NARRATION".equalsIgnoreCase(endTag)) vchNarration = value;
                                        else if ("PLACEOFSUPPLY".equalsIgnoreCase(endTag)) vchPlaceOfSupply = value;
                                        else if ("ISCANCELLED".equalsIgnoreCase(endTag)) vchCancelled = "Yes".equalsIgnoreCase(value);
                                        else if ("ISDELETED".equalsIgnoreCase(endTag) && "Yes".equalsIgnoreCase(value)) vchCancelled = true;
                                        else if ("ISOPTIONAL".equalsIgnoreCase(endTag)) vchOptional = "Yes".equalsIgnoreCase(value);
                                    }
                                }

                                if (inNestedAcctAlloc && "ACCOUNTINGALLOCATIONS.LIST".equalsIgnoreCase(endTag)) {
                                    inNestedAcctAlloc = false;
                                    if (legLedger != null) {
                                        BigDecimal amt = parseLeadingNumber(legAmount).abs();
                                        DrCr side = "Yes".equalsIgnoreCase(legPositive) ? DrCr.DR : DrCr.CR;
                                        nestedLedgerLegs.add(new ParsedLedgerLeg(legLedger, side, amt));
                                    }
                                } else if (inTopLedgerEntry && isLedgerEntryListTag(endTag)) {
                                    inTopLedgerEntry = false;
                                    if (legLedger != null) {
                                        BigDecimal amt = parseLeadingNumber(legAmount).abs();
                                        DrCr side = "Yes".equalsIgnoreCase(legPositive) ? DrCr.DR : DrCr.CR;
                                        topLedgerLegs.add(new ParsedLedgerLeg(legLedger, side, amt));
                                    }
                                } else if (inInventoryEntry && isInventoryEntryListTag(endTag)) {
                                    inInventoryEntry = false;
                                    if (invName != null) {
                                        invLegs.add(new ParsedInventoryLeg(
                                                invName,
                                                parseLeadingNumber(invQty).abs(),
                                                parseLeadingNumber(invRate).abs(),
                                                parseLeadingNumber(invDiscount).abs(),
                                                parseLeadingNumber(invAmount).abs()
                                        ));
                                    }
                                }
                                entityDepth = Math.max(0, entityDepth - 1);
                            }
                        }
                        case NONE -> {
                        }
                    }
                    currentTag = null;
                    textBuf.setLength(0);
                }
            }
        } finally {
            r.close();
        }
        return new ParsedXmlBundle(groups, ledgers, units, stockGroups, stockItems, vouchers);
    }

    private static ImportSummary applyMasters(
            ParsedXmlBundle bundle,
            AccountMasterService accountService,
            InventoryMasterService inventoryService
    ) {
        List<String> logs = new ArrayList<>();
        int imported = 0;
        int skipped = 0;

        Map<String, AccountGroup> groupByLowerName = new HashMap<>();
        for (AccountGroup g : accountService.listAllGroups()) {
            groupByLowerName.put(g.name().toLowerCase(Locale.ROOT), g);
        }

        // 1. Custom Account Groups (dependency-resolved)
        List<ParsedGroup> remainingGroups = new ArrayList<>();
        for (ParsedGroup pg : bundle.groups()) {
            if (!groupExists(groupByLowerName, pg.name())) {
                remainingGroups.add(pg);
            }
        }
        boolean progress = true;
        while (progress && !remainingGroups.isEmpty()) {
            progress = false;
            List<ParsedGroup> nextPass = new ArrayList<>();
            for (ParsedGroup pg : remainingGroups) {
                if (groupExists(groupByLowerName, pg.name())) {
                    continue;
                }
                if (pg.parentName() == null || "Primary".equalsIgnoreCase(pg.parentName())) {
                    continue;
                }
                AccountGroup parent = resolveGroup(groupByLowerName, pg.parentName());
                if (parent != null) {
                    try {
                        AccountGroup created = accountService.createSubGroup(pg.name(), parent.id());
                        groupByLowerName.put(created.name().toLowerCase(Locale.ROOT), created);
                        imported++;
                        logs.add("Imported Group: " + created.name() + " (under " + parent.name() + ")");
                        progress = true;
                    } catch (Exception ex) {
                        skipped++;
                        logs.add("Skipped Group '" + pg.name() + "': " + ex.getMessage());
                    }
                } else {
                    nextPass.add(pg);
                }
            }
            remainingGroups = nextPass;
        }
        for (ParsedGroup unresolved : remainingGroups) {
            skipped++;
            logs.add("Skipped Group '" + unresolved.name() + "': parent group not found (" + unresolved.parentName() + ")");
        }

        // 2. Account Ledgers
        Set<String> existingLedgers = new HashSet<>();
        for (Ledger existing : accountService.listActiveLedgers()) {
            existingLedgers.add(existing.name().toLowerCase(Locale.ROOT));
        }
        AccountGroup fallbackGroup = Optional.ofNullable(resolveGroup(groupByLowerName, "Sundry Debtors"))
                .orElseGet(() -> accountService.listAllGroups().getFirst());

        for (ParsedLedger pl : bundle.ledgers()) {
            if (existingLedgers.contains(pl.name().toLowerCase(Locale.ROOT))) {
                skipped++;
                logs.add("Skipped existing Ledger: " + pl.name());
                continue;
            }
            try {
                AccountGroup targetGroup = pl.parentGroup() != null
                        ? Optional.ofNullable(resolveGroup(groupByLowerName, pl.parentGroup())).orElse(fallbackGroup)
                        : fallbackGroup;
                BigDecimal rawOb = parseLeadingNumber(pl.openingBalance());
                DrCr side = rawOb.signum() < 0 ? DrCr.DR : DrCr.CR;
                String state = pl.stateCode();
                if ((state == null || state.isBlank()) && pl.gstin() != null && pl.gstin().length() >= 2
                        && Character.isDigit(pl.gstin().charAt(0)) && Character.isDigit(pl.gstin().charAt(1))) {
                    state = pl.gstin().substring(0, 2);
                }
                accountService.createLedger(pl.name(), targetGroup.id(), rawOb.abs(), side, pl.gstin(), state);
                existingLedgers.add(pl.name().toLowerCase(Locale.ROOT));
                imported++;
                logs.add("Imported Ledger: " + pl.name() + " (" + targetGroup.name() + ")");
            } catch (Exception ex) {
                skipped++;
                logs.add("Skipped Ledger '" + pl.name() + "': " + ex.getMessage());
            }
        }

        // 3. Inventory Units, Stock Groups, and Stock Items (when InventoryMasterService is available)
        if (inventoryService != null) {
            for (ParsedUnit pu : bundle.units()) {
                try {
                    boolean existed = inventoryService.listUnits().stream()
                            .anyMatch(u -> u.symbol().equalsIgnoreCase(pu.symbol()));
                    UnitOfMeasure u = inventoryService.getOrCreateUnit(
                            pu.symbol(), pu.formalName(), pu.uqcCode(), pu.decimalPlaces());
                    if (!existed) {
                        imported++;
                        logs.add("Imported Unit: " + u.symbol());
                    }
                } catch (Exception ex) {
                    skipped++;
                    logs.add("Skipped Unit '" + pu.symbol() + "': " + ex.getMessage());
                }
            }

            Map<String, StockGroup> stockGroupsByLower = new HashMap<>();
            for (StockGroup sg : inventoryService.listStockGroups()) {
                stockGroupsByLower.put(sg.name().toLowerCase(Locale.ROOT), sg);
            }
            for (ParsedStockGroup psg : bundle.stockGroups()) {
                if (!stockGroupsByLower.containsKey(psg.name().toLowerCase(Locale.ROOT))) {
                    try {
                        Long parentId = psg.parentName() != null
                                ? Optional.ofNullable(stockGroupsByLower.get(psg.parentName().toLowerCase(Locale.ROOT)))
                                .map(StockGroup::id).orElse(null)
                                : null;
                        StockGroup created = inventoryService.getOrCreateStockGroup(psg.name(), parentId);
                        stockGroupsByLower.put(created.name().toLowerCase(Locale.ROOT), created);
                        imported++;
                        logs.add("Imported Stock Group: " + created.name());
                    } catch (Exception ex) {
                        skipped++;
                        logs.add("Skipped Stock Group '" + psg.name() + "': " + ex.getMessage());
                    }
                }
            }

            Set<String> existingItems = new HashSet<>();
            for (StockItem item : inventoryService.listActiveItems()) {
                existingItems.add(item.name().toLowerCase(Locale.ROOT));
            }
            UnitOfMeasure defaultUnit = inventoryService.listUnits().stream()
                    .findFirst()
                    .orElseGet(() -> inventoryService.getOrCreateUnit("Nos", "Numbers", "NOS", 0));

            for (ParsedStockItem psi : bundle.stockItems()) {
                if (existingItems.contains(psi.name().toLowerCase(Locale.ROOT))) {
                    skipped++;
                    logs.add("Skipped existing Stock Item: " + psi.name());
                    continue;
                }
                try {
                    UnitOfMeasure unit = (psi.baseUnit() != null && !psi.baseUnit().isBlank())
                            ? inventoryService.getOrCreateUnit(psi.baseUnit(), psi.baseUnit(), "OTH", 0)
                            : defaultUnit;
                    Long sgId = null;
                    if (psi.stockGroup() != null && !psi.stockGroup().isBlank()
                            && !"Primary".equalsIgnoreCase(psi.stockGroup())) {
                        StockGroup sg = stockGroupsByLower.get(psi.stockGroup().toLowerCase(Locale.ROOT));
                        if (sg == null) {
                            sg = inventoryService.getOrCreateStockGroup(psi.stockGroup(), null);
                            stockGroupsByLower.put(sg.name().toLowerCase(Locale.ROOT), sg);
                        }
                        sgId = sg.id();
                    }
                    BigDecimal qty = parseLeadingNumber(psi.openingQty()).abs();
                    BigDecimal rate = parseLeadingNumber(psi.openingRate()).abs();
                    if (rate.signum() == 0 && qty.signum() > 0) {
                        BigDecimal val = parseLeadingNumber(psi.openingValue()).abs();
                        if (val.signum() > 0) {
                            rate = val.divide(qty, 4, RoundingMode.HALF_UP);
                        }
                    }
                    inventoryService.createStockItem(
                            psi.name(),
                            sgId,
                            unit.id(),
                            psi.hsnCode(),
                            resolveTaxability(psi.taxability()),
                            parseLeadingNumber(psi.gstRate()).abs(),
                            qty,
                            rate
                    );
                    existingItems.add(psi.name().toLowerCase(Locale.ROOT));
                    imported++;
                    logs.add("Imported Stock Item: " + psi.name() + " (" + unit.symbol() + ")");
                } catch (Exception ex) {
                    skipped++;
                    logs.add("Skipped Stock Item '" + psi.name() + "': " + ex.getMessage());
                }
            }
        }

        return new ImportSummary(imported, skipped, logs);
    }

    private static ImportSummary applyVouchers(
            ParsedXmlBundle bundle,
            AccountMasterService accountService,
            InventoryMasterService inventoryService,
            VoucherService voucherService
    ) {
        List<String> logs = new ArrayList<>();
        int imported = 0;
        int skipped = 0;

        Map<String, Ledger> ledgersByLower = new HashMap<>();
        for (Ledger l : accountService.listActiveLedgers()) {
            ledgersByLower.put(l.name().toLowerCase(Locale.ROOT), l);
        }
        Map<String, StockItem> itemsByLower = new HashMap<>();
        if (inventoryService != null) {
            for (StockItem item : inventoryService.listActiveItems()) {
                itemsByLower.put(item.name().toLowerCase(Locale.ROOT), item);
            }
        }

        for (ParsedVoucher pv : bundle.vouchers()) {
            if (pv.cancelled()) {
                skipped++;
                logs.add("Skipped cancelled Voucher #" + (pv.vchNo() == null ? "?" : pv.vchNo()));
                continue;
            }
            try {
                VoucherParentType type = resolveVoucherType(pv.vchType());
                LocalDate date = parseXmlDate(pv.dateStr());
                LocalDate effDate = pv.effectiveDateStr() != null ? parseXmlDate(pv.effectiveDateStr()) : date;
                LocalDate refDate = pv.referenceDateStr() != null ? parseXmlDate(pv.referenceDateStr()) : null;

                List<ParsedLedgerLeg> selectedLegs = selectBalancedOrCombinedLegs(
                        pv.topLevelLedgerLegs(), pv.nestedAllocationLedgerLegs());

                List<VoucherEntry> entries = new ArrayList<>();
                List<String> missingLedgers = new ArrayList<>();
                for (ParsedLedgerLeg leg : selectedLegs) {
                    Ledger matched = ledgersByLower.get(leg.ledgerName().toLowerCase(Locale.ROOT));
                    if (matched == null) {
                        missingLedgers.add(leg.ledgerName());
                    } else if (leg.amount().signum() > 0) {
                        entries.add(new VoucherEntry(
                                0L, entries.size() + 1, matched.id(), matched.name(),
                                leg.side(), leg.amount(), null, null, null, null
                        ));
                    }
                }
                if (!missingLedgers.isEmpty()) {
                    skipped++;
                    logs.add("Skipped Voucher #" + pv.vchNo() + ": missing ledger(s) " + String.join(", ", missingLedgers));
                    continue;
                }

                List<VoucherInventoryEntry> invEntries = new ArrayList<>();
                MovementType movement = (type == VoucherParentType.PURCHASE || type == VoucherParentType.CREDIT_NOTE)
                        ? MovementType.IN : MovementType.OUT;
                for (ParsedInventoryLeg inv : pv.inventoryLegs()) {
                    StockItem matchedItem = itemsByLower.get(inv.itemName().toLowerCase(Locale.ROOT));
                    if (matchedItem != null && inv.qty().signum() > 0) {
                        invEntries.add(new VoucherInventoryEntry(
                                0L, invEntries.size() + 1, matchedItem.id(), matchedItem.name(),
                                null, movement, inv.qty(), inv.rate(), inv.discountPercent(), inv.amount(),
                                matchedItem.hsnSacCode(), matchedItem.gstRate(),
                                MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO
                        ));
                    }
                }

                Ledger partyLedger = pv.partyLedgerName() != null
                        ? ledgersByLower.get(pv.partyLedgerName().toLowerCase(Locale.ROOT))
                        : null;

                Voucher draft = new Voucher(
                        0L,
                        pv.vchNo(),
                        0L,
                        type,
                        date,
                        effDate,
                        pv.reference(),
                        refDate,
                        partyLedger != null ? partyLedger.id() : null,
                        partyLedger != null ? partyLedger.name() : pv.partyLedgerName(),
                        pv.narration(),
                        MoneyUtils.ZERO,
                        VoucherStatus.POSTED,
                        pv.optional(),
                        resolveStateCodeFromName(pv.placeOfSupply()),
                        entries,
                        invEntries
                );
                voucherService.postVoucher(draft);
                imported++;
                logs.add("Imported " + type.getDisplayName() + " #" + (pv.vchNo() == null ? "(Auto)" : pv.vchNo()));
            } catch (Exception ex) {
                skipped++;
                logs.add("Skipped Voucher #" + pv.vchNo() + ": " + ex.getMessage());
            }
        }
        return new ImportSummary(imported, skipped, logs);
    }

    private static List<ParsedLedgerLeg> selectBalancedOrCombinedLegs(
            List<ParsedLedgerLeg> topLevel,
            List<ParsedLedgerLeg> nested
    ) {
        if (nested.isEmpty() || isBalanced(topLevel)) {
            return topLevel;
        }
        List<ParsedLedgerLeg> combined = new ArrayList<>(topLevel.size() + nested.size());
        combined.addAll(topLevel);
        combined.addAll(nested);
        return combined;
    }

    private static boolean isBalanced(List<ParsedLedgerLeg> legs) {
        if (legs == null || legs.isEmpty()) {
            return false;
        }
        BigDecimal dr = BigDecimal.ZERO;
        BigDecimal cr = BigDecimal.ZERO;
        for (ParsedLedgerLeg leg : legs) {
            if (leg.side() == DrCr.DR) dr = dr.add(leg.amount());
            else cr = cr.add(leg.amount());
        }
        return dr.signum() > 0 && dr.compareTo(cr) == 0;
    }

    private static String readSanitizedXml(Path sourceXml) throws Exception {
        byte[] bytes = Files.readAllBytes(sourceXml);
        String xmlText = decodeWithBomDetection(bytes);
        return stripInvalidXmlCharsAndRefs(xmlText);
    }

    static String decodeWithBomDetection(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        int offset = 0;
        Charset charset = StandardCharsets.UTF_8;
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            offset = 3;
            charset = StandardCharsets.UTF_8;
        } else if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            offset = 2;
            charset = StandardCharsets.UTF_16LE;
        } else if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            offset = 2;
            charset = StandardCharsets.UTF_16BE;
        } else if (bytes.length >= 4 && bytes[0] != 0 && bytes[1] == 0 && bytes[2] != 0 && bytes[3] == 0) {
            charset = StandardCharsets.UTF_16LE;
        } else if (bytes.length >= 4 && bytes[0] == 0 && bytes[1] != 0 && bytes[2] == 0 && bytes[3] != 0) {
            charset = StandardCharsets.UTF_16BE;
        }
        String decoded = new String(bytes, offset, bytes.length - offset, charset);
        if (!decoded.isEmpty() && decoded.charAt(0) == '\uFEFF') {
            return decoded.substring(1);
        }
        return decoded;
    }

    private static String stripInvalidXmlCharsAndRefs(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder cleaned = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == 0x9 || c == 0xA || c == 0xD
                    || (c >= 0x20 && c <= 0xD7FF)
                    || (c >= 0xE000 && c <= 0xFFFD)) {
                cleaned.append(c);
            }
        }
        Matcher m = NUMERIC_CHAR_REF.matcher(cleaned);
        StringBuilder finalOut = new StringBuilder(cleaned.length());
        int last = 0;
        while (m.find()) {
            String ref = m.group(1);
            int codePoint = ref.startsWith("x") || ref.startsWith("X")
                    ? Integer.parseInt(ref.substring(1), 16)
                    : Integer.parseInt(ref, 10);
            boolean validXmlChar = codePoint == 0x9 || codePoint == 0xA || codePoint == 0xD
                    || (codePoint >= 0x20 && codePoint <= 0xD7FF)
                    || (codePoint >= 0xE000 && codePoint <= 0xFFFD)
                    || (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
            if (!validXmlChar) {
                finalOut.append(cleaned, last, m.start());
                last = m.end();
            }
        }
        if (last == 0) {
            return cleaned.toString();
        }
        finalOut.append(cleaned, last, cleaned.length());
        return finalOut.toString();
    }

    private static boolean isLedgerEntryListTag(String tagName) {
        return "ALLLEDGERENTRIES.LIST".equalsIgnoreCase(tagName)
                || "LEDGERENTRIES.LIST".equalsIgnoreCase(tagName);
    }

    private static boolean isInventoryEntryListTag(String tagName) {
        return "ALLINVENTORYENTRIES.LIST".equalsIgnoreCase(tagName)
                || "INVENTORYENTRIES.LIST".equalsIgnoreCase(tagName)
                || "INVENTORYENTRIESIN.LIST".equalsIgnoreCase(tagName)
                || "INVENTORYENTRIESOUT.LIST".equalsIgnoreCase(tagName);
    }

    private static boolean groupExists(Map<String, AccountGroup> groupByLowerName, String name) {
        return resolveGroup(groupByLowerName, name) != null;
    }

    private static AccountGroup resolveGroup(Map<String, AccountGroup> groupByLowerName, String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return null;
        }
        String lower = rawName.trim().toLowerCase(Locale.ROOT);
        AccountGroup direct = groupByLowerName.get(lower);
        if (direct != null) {
            return direct;
        }
        String alias = TALLY_GROUP_ALIASES.get(lower);
        if (alias != null) {
            return groupByLowerName.get(alias.toLowerCase(Locale.ROOT));
        }
        return null;
    }

    private static BigDecimal parseLeadingNumber(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        Matcher m = LEADING_NUMBER.matcher(raw.trim());
        if (!m.find()) {
            return BigDecimal.ZERO;
        }
        return MoneyUtils.of(m.group().replace(",", ""));
    }

    private static String extractUqcPrefix(String raw) {
        if (raw == null || raw.isBlank()) {
            return "OTH";
        }
        int dash = raw.indexOf('-');
        String token = (dash > 0 ? raw.substring(0, dash) : raw).trim();
        return token.length() <= 6 ? token.toUpperCase(Locale.ROOT) : token.substring(0, 3).toUpperCase(Locale.ROOT);
    }

    private static GstTaxability resolveTaxability(String raw) {
        if (raw == null || raw.isBlank()) {
            return GstTaxability.TAXABLE;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("exempt")) return GstTaxability.EXEMPT;
        if (lower.contains("nil")) return GstTaxability.NIL_RATED;
        if (lower.contains("non")) return GstTaxability.NON_GST;
        return GstTaxability.TAXABLE;
    }

    private static String resolveStateCodeFromName(String stateName) {
        if (stateName == null || stateName.isBlank()) {
            return null;
        }
        String s = stateName.trim();
        if (s.length() == 2 && s.chars().allMatch(Character::isDigit)) {
            return s;
        }
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "jammu and kashmir", "jammu & kashmir" -> "01";
            case "himachal pradesh" -> "02";
            case "punjab" -> "03";
            case "chandigarh" -> "04";
            case "uttarakhand" -> "05";
            case "haryana" -> "06";
            case "delhi" -> "07";
            case "rajasthan" -> "08";
            case "uttar pradesh" -> "09";
            case "bihar" -> "10";
            case "sikkim" -> "11";
            case "arunachal pradesh" -> "12";
            case "nagaland" -> "13";
            case "manipur" -> "14";
            case "mizoram" -> "15";
            case "tripura" -> "16";
            case "meghalaya" -> "17";
            case "assam" -> "18";
            case "west bengal" -> "19";
            case "jharkhand" -> "20";
            case "odisha", "orissa" -> "21";
            case "chhattisgarh" -> "22";
            case "madhya pradesh" -> "23";
            case "gujarat" -> "24";
            case "dadra and nagar haveli and daman and diu", "daman and diu" -> "26";
            case "maharashtra" -> "27";
            case "karnataka" -> "29";
            case "goa" -> "30";
            case "lakshadweep" -> "31";
            case "kerala" -> "32";
            case "tamil nadu" -> "33";
            case "puducherry", "pondicherry" -> "34";
            case "andaman and nicobar islands" -> "35";
            case "telangana" -> "36";
            case "andhra pradesh" -> "37";
            case "ladakh" -> "38";
            default -> null;
        };
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static XMLInputFactory secureInputFactory() throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        return factory;
    }

    private static void writeEnvelopeHeader(XMLStreamWriter w, String reportName) throws Exception {
        w.writeStartElement("HEADER");
        writeSimpleElement(w, "TALLYREQUEST", "Import Data");
        writeSimpleElement(w, "TYPE", "Data");
        writeSimpleElement(w, "ID", reportName);
        w.writeEndElement();
    }

    private static void writeSimpleElement(XMLStreamWriter w, String tag, String value) throws Exception {
        w.writeStartElement(tag);
        w.writeCharacters(value == null ? "" : value);
        w.writeEndElement();
    }

    private static VoucherParentType resolveVoucherType(String name) {
        if (name == null) return VoucherParentType.JOURNAL;
        for (VoucherParentType t : VoucherParentType.values()) {
            if (t.getDisplayName().equalsIgnoreCase(name.trim()) || t.name().equalsIgnoreCase(name.trim())) {
                return t;
            }
        }
        return VoucherParentType.JOURNAL;
    }

    private static LocalDate parseXmlDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return LocalDate.now();
        }
        String trimmed = raw.trim();
        if (trimmed.length() == 8 && trimmed.chars().allMatch(Character::isDigit)) {
            return LocalDate.parse(trimmed, XML_DATE_FMT);
        }
        if (trimmed.matches("\\d{1,2}-[A-Za-z]{3}-\\d{4}")) {
            return LocalDate.parse(trimmed, ALT_DATE_FMT);
        }
        return LocalDate.parse(trimmed);
    }
}
