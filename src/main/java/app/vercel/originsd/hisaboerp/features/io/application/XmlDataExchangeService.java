package app.vercel.originsd.hisaboerp.features.io.application;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * High-speed streaming StAX XML parser and generator for Master.xml and DayBook.xml
 * (compatible with Tally ERP 9 XML envelope format).
 */
public final class XmlDataExchangeService {

    private static final DateTimeFormatter XML_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    public record ImportSummary(int importedCount, int skippedCount, List<String> logs) {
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
            throw new IllegalStateException("Failed to export Master.xml to " + targetXml, e);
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
            throw new IllegalStateException("Failed to export DayBook.xml to " + targetXml, e);
        }
    }

    public static ImportSummary importMastersXml(Path sourceXml, AccountMasterService accountService) {
        List<String> logs = new ArrayList<>();
        int imported = 0;
        int skipped = 0;

        XMLInputFactory factory = secureInputFactory();
        List<AccountGroup> groups = accountService.listAllGroups();

        try (InputStream in = Files.newInputStream(sourceXml)) {
            XMLStreamReader r = factory.createXMLStreamReader(in, StandardCharsets.UTF_8.name());
            String currentTag = null;
            boolean inLedger = false;
            String ledgerName = null;
            String parentGroup = null;
            String openingBalance = null;
            String gstin = null;

            while (r.hasNext()) {
                int event = r.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    currentTag = r.getLocalName();
                    if ("LEDGER".equalsIgnoreCase(currentTag)) {
                        inLedger = true;
                        ledgerName = r.getAttributeValue(null, "NAME");
                        parentGroup = null;
                        openingBalance = "0";
                        gstin = null;
                    }
                } else if (event == XMLStreamConstants.CHARACTERS && inLedger && currentTag != null) {
                    String text = r.getText().trim();
                    if (!text.isEmpty()) {
                        if ("NAME".equalsIgnoreCase(currentTag) && (ledgerName == null || ledgerName.isBlank())) {
                            ledgerName = text;
                        } else if ("PARENT".equalsIgnoreCase(currentTag)) {
                            parentGroup = text;
                        } else if ("OPENINGBALANCE".equalsIgnoreCase(currentTag)) {
                            openingBalance = text;
                        } else if ("PARTYGSTIN".equalsIgnoreCase(currentTag)) {
                            gstin = text;
                        }
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    if ("LEDGER".equalsIgnoreCase(r.getLocalName()) && inLedger) {
                        inLedger = false;
                        if (ledgerName != null && !ledgerName.isBlank()) {
                            try {
                                String targetGroupName = parentGroup != null ? parentGroup : "Sundry Debtors";
                                long groupId = groups.stream()
                                        .filter(g -> g.name().equalsIgnoreCase(targetGroupName))
                                        .map(AccountGroup::id)
                                        .findFirst()
                                        .orElse(groups.getFirst().id());

                                BigDecimal rawOb = MoneyUtils.of(openingBalance);
                                DrCr side = rawOb.signum() < 0 ? DrCr.DR : DrCr.CR;
                                accountService.createLedger(ledgerName, groupId, rawOb.abs(), side, gstin, null);
                                imported++;
                                logs.add("Imported Ledger: " + ledgerName);
                            } catch (Exception ex) {
                                skipped++;
                                logs.add("Skipped Ledger '" + ledgerName + "': " + ex.getMessage());
                            }
                        }
                    }
                    currentTag = null;
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to import Master.xml from " + sourceXml, e);
        }
        return new ImportSummary(imported, skipped, logs);
    }

    public static ImportSummary importDayBookXml(
            Path sourceXml,
            AccountMasterService accountService,
            VoucherService voucherService
    ) {
        List<String> logs = new ArrayList<>();
        int imported = 0;
        int skipped = 0;
        List<Ledger> ledgers = accountService.listActiveLedgers();
        XMLInputFactory factory = secureInputFactory();

        try (InputStream in = Files.newInputStream(sourceXml)) {
            XMLStreamReader r = factory.createXMLStreamReader(in, StandardCharsets.UTF_8.name());
            String currentTag = null;
            boolean inVoucher = false;
            boolean inEntry = false;

            String vchType = null;
            String vchDateStr = null;
            String vchNo = null;
            String narration = null;
            List<VoucherEntry> entries = new ArrayList<>();

            String entryLedger = null;
            String entryPositive = null;
            String entryAmount = null;

            while (r.hasNext()) {
                int event = r.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    currentTag = r.getLocalName();
                    if ("VOUCHER".equalsIgnoreCase(currentTag)) {
                        inVoucher = true;
                        vchType = r.getAttributeValue(null, "VCHTYPE");
                        vchDateStr = null;
                        vchNo = null;
                        narration = null;
                        entries = new ArrayList<>();
                    } else if (inVoucher && "ALLLEDGERENTRIES.LIST".equalsIgnoreCase(currentTag)) {
                        inEntry = true;
                        entryLedger = null;
                        entryPositive = "Yes";
                        entryAmount = "0";
                    }
                } else if (event == XMLStreamConstants.CHARACTERS && inVoucher && currentTag != null) {
                    String text = r.getText().trim();
                    if (!text.isEmpty()) {
                        if (inEntry) {
                            if ("LEDGERNAME".equalsIgnoreCase(currentTag)) entryLedger = text;
                            else if ("ISDEEMEDPOSITIVE".equalsIgnoreCase(currentTag)) entryPositive = text;
                            else if ("AMOUNT".equalsIgnoreCase(currentTag)) entryAmount = text;
                        } else {
                            if ("DATE".equalsIgnoreCase(currentTag)) vchDateStr = text;
                            else if ("VOUCHERTYPENAME".equalsIgnoreCase(currentTag)) vchType = text;
                            else if ("VOUCHERNUMBER".equalsIgnoreCase(currentTag)) vchNo = text;
                            else if ("NARRATION".equalsIgnoreCase(currentTag)) narration = text;
                        }
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    String endTag = r.getLocalName();
                    if ("ALLLEDGERENTRIES.LIST".equalsIgnoreCase(endTag) && inEntry) {
                        inEntry = false;
                        if (entryLedger != null) {
                            final String targetName = entryLedger;
                            Optional<Ledger> matched = ledgers.stream()
                                    .filter(l -> l.name().equalsIgnoreCase(targetName))
                                    .findFirst();
                            if (matched.isPresent()) {
                                BigDecimal amt = MoneyUtils.of(entryAmount).abs();
                                DrCr side = "Yes".equalsIgnoreCase(entryPositive) ? DrCr.DR : DrCr.CR;
                                entries.add(new VoucherEntry(
                                        0L, entries.size() + 1, matched.get().id(), matched.get().name(),
                                        side, amt, null, null, null, null
                                ));
                            }
                        }
                    } else if ("VOUCHER".equalsIgnoreCase(endTag) && inVoucher) {
                        inVoucher = false;
                        try {
                            VoucherParentType type = resolveVoucherType(vchType);
                            LocalDate date = parseXmlDate(vchDateStr);
                            Voucher draft = new Voucher(
                                    0L, vchNo, 0L, type, date, date, null, null, null, null,
                                    narration, MoneyUtils.ZERO, VoucherStatus.POSTED, false, null,
                                    entries, List.of()
                            );
                            voucherService.postVoucher(draft);
                            imported++;
                            logs.add("Imported " + type.getDisplayName() + " #" + vchNo);
                        } catch (Exception ex) {
                            skipped++;
                            logs.add("Skipped Voucher #" + vchNo + ": " + ex.getMessage());
                        }
                    }
                    currentTag = null;
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to import DayBook.xml from " + sourceXml, e);
        }
        return new ImportSummary(imported, skipped, logs);
    }

    private static XMLInputFactory secureInputFactory() {
        XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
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
        if (raw.length() == 8 && raw.chars().allMatch(Character::isDigit)) {
            return LocalDate.parse(raw, XML_DATE_FMT);
        }
        return LocalDate.parse(raw);
    }
}
