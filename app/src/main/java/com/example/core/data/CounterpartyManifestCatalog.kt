package com.example.core.data

import com.example.core.protocol.CounterpartyContact
import com.example.core.protocol.CusipAndQuantEngine
import com.example.core.protocol.ParliamentContact
import com.example.core.protocol.ProtocolBlock
import com.example.core.protocol.QuantSuiteOutput

/**
 * Verified 24 institutional/regulatory/custody records from sec_13f_filings_contacts_manifest
 * and verified UK Parliament baseline institutional contacts, plus deterministic Markdown & CSV exporters.
 */
object CounterpartyManifestCatalog {

  val sec13fCounterparties: List<CounterpartyContact> = listOf(
    CounterpartyContact("13f-pnc-group", "Form 13F Primary Manager", "The PNC Financial Services Group, Inc.", "Joan L. Gulley", "Vice President (13F Signatory)", "investor.relations@pnc.com", "(412) 768-8416", "249 Fifth Ave, Pittsburgh, PA 15222", "28-1235", "13F-HR PNC Q3 2002"),
    CounterpartyContact("13f-blackrock", "Form 13F Included Manager", "BlackRock, Inc.", "Institutional Desk", "Included Investment Manager", "", "", "New York, NY", "28-5703", "13F-HR PNC Q3 2002"),
    CounterpartyContact("13f-hilliard", "Form 13F Included Manager", "J.J.B. Hilliard, W.L. Lyons, Inc.", "Institutional Desk", "Included Investment Manager", "", "", "Louisville, KY", "28-1500", "13F-HR PNC Q3 2002"),
    CounterpartyContact("13f-pnc-bancorp", "Form 13F Included Manager", "PNC Bancorp, Inc.", "Institutional Desk", "Included Investment Manager", "", "", "Wilmington, DE", "28-4750", "13F-HR PNC Q3 2002"),
    CounterpartyContact("13f-pnc-de", "Form 13F Included Manager", "PNC Bank, Delaware", "Institutional Desk", "Included Investment Manager", "", "", "222 Delaware Ave, Wilmington, DE 19801", "28-4580", "13F-HR PNC Q3 2002"),
    CounterpartyContact("13f-pnc-na", "Form 13F Included Manager", "PNC Bank, National Association", "Institutional Onboarding", "Corporate Treasury & Trust", "corporate.onboarding@pnc.com", "1-800-762-1631", "One East Pratt St, Baltimore, MD 21202", "28-5284", "13F-HR PNC Q3 2002"),
    CounterpartyContact("13f-pnc-iam", "Custodian / DDA Onboarding", "PNC Institutional Asset Management", "Institutional Specialist", "Corporate Treasury & Trust Servicing", "corporate.onboarding@pnc.com", "(216) 222-3921", "One East Pratt St, 5th Fl, Baltimore, MD 21202", "28-1235 / 28-5284", "DDA Onboarding Protocol"),
    CounterpartyContact("13f-pnc-ir", "13F Normalization Desk", "PNC Financial Services Investor Relations", "13F CUSIP Normalization Desk", "SEC 13F Reporting & IR", "investor.relations@pnc.com", "(412) 762-1933", "300 Fifth Ave, Pittsburgh, PA 15222", "28-1235", "13F-HR PNC Q3 2002"),
    CounterpartyContact("13f-centrus-ceo", "13F Issuer / Officer", "Centrus Energy Corp. (f/k/a USEC Inc.)", "William H. Timbers, Jr.", "President & CEO", "corpcomm@usec.com", "(301) 564-3200", "6903 Rockledge Dr, Bethesda, MD 20817", "SEC File 1-14287", "Form 10-K / Form 8-K"),
    CounterpartyContact("13f-centrus-cfo1", "13F Issuer / Officer", "Centrus Energy Corp. (f/k/a USEC Inc.)", "Henry Z. Shelton, Jr.", "SVP & Chief Financial Officer", "corpcomm@usec.com", "(301) 564-3200", "6903 Rockledge Dr, Bethesda, MD 20817", "SEC File 1-14287", "Form 10-K Annual Report"),
    CounterpartyContact("13f-centrus-cfo2", "13F Issuer / Officer", "Centrus Energy Corp. (f/k/a USEC Inc.)", "John C. Barpoulis", "SVP & Chief Financial Officer", "corpcomm@usec.com", "(301) 564-3200", "6903 Rockledge Dr, Bethesda, MD 20817", "SEC File 1-14287", "Form 8-K Reorganization"),
    CounterpartyContact("13f-usec-treas", "13F Issuer / Treasurer", "United States Enrichment Corp.", "Stephen S. Greene", "VP Finance & Treasurer", "corpcomm@usec.com", "(301) 564-3200", "6903 Rockledge Dr, Bethesda, MD 20817", "SEC File 1-14287", "Form 8-K Reorganization"),
    CounterpartyContact("13f-centrus-ir", "13F Issuer / IR", "Centrus Energy Corp.", "Steven Wingfield", "Investor Relations Officer", "corpcomm@usec.com", "(301) 564-3354", "6903 Rockledge Dr, Bethesda, MD 20817", "SEC File 1-14287", "Form 8-K IR Contact"),
    CounterpartyContact("13f-centrus-media", "13F Issuer / Media", "Centrus Energy Corp.", "Paul Jacobson", "Media Relations Officer", "corpcomm@usec.com", "(301) 564-3399", "6903 Rockledge Dr, Bethesda, MD 20817", "SEC File 1-14287", "Form 8-K Media Contact"),
    CounterpartyContact("13f-delaware-trust", "Indenture Trustee", "Delaware Trust Company, N.A.", "Alan R. Halpern", "VP Corporate Trust Administration", "csctrust@cscinfo.com", "(302) 636-8666", "2711 Centerville Rd, Ste 220, Wilmington, DE 19808", "Indenture 14-10492", "Form 8-K Indenture"),
    CounterpartyContact("13f-ropes-gray", "Issuer Counsel", "Ropes & Gray LLP", "Mark R. Somerstein, Esq.", "Partner / Reorganization Counsel", "mark.somerstein@ropesgray.com", "(212) 596-9000", "1211 Avenue of the Americas, New York, NY 10036", "Case No. 14-10492", "Chapter 11 Counsel"),
    CounterpartyContact("13f-computershare", "Transfer Agent / Claims", "Computershare Trust Company, N.A.", "Corporate Actions Admin", "Successor Transfer Agent & Claims Desk", "", "(781) 575-2000", "150 Royall St, Canton, MA 02021", "NYSE: LEU Agent", "Class 4 Distribution"),
    CounterpartyContact("13f-bny-dtc", "Depository Clearinghouse", "The Bank of New York Mellon", "DTC Participant Officer", "DTC Participant Clearing (#0901)", "", "(212) 495-1784", "240 Greenwich St, New York, NY 10286", "DTC #0901 / IRVTUS3N", "Book-Entry Clearing"),
    CounterpartyContact("13f-psdle-trustee", "Principal Trustee", "PSDLEF Sovereign Exchange Trust / ADR LLC", "Caustin Lee McLaughlin", "Managing Director / Principal Trustee", "Xaustino@hotmail.com", "", "100 N. Woodington Rd, Baltimore, MD 21229", "Subchapter V 24-2383", "Case 24-C-26-003970"),
    CounterpartyContact("13f-psdle-cotrustee", "Co-Trustee / Compliance", "PSDLEF Sovereign Exchange Trust", "Juan Jose Fernandez", "Co-Trustee / Dual-Sig Authority", "Xaustino@hotmail.com", "", "100 N. Woodington Rd, Baltimore, MD 21229", "Md. § 14.5-408", "Dual-Sig Master Matrix"),
    CounterpartyContact("13f-sec", "Regulatory Agency", "U.S. Securities and Exchange Commission", "Form 13F Intake Officer", "Division of Investment Management", "", "(202) 551-6989", "450 Fifth St N.W., Washington, D.C. 20549", "Rule 13f-1", "SEC 13(f) Securities List"),
    CounterpartyContact("13f-baltimore-court", "Judicial Court Intake", "Circuit Court for Baltimore City", "Civil Equity Division Clerk", "Courthouse East Room 462", "saocircuitcourtmdec@stattorney.org", "(410) 333-3722", "111 N. Calvert St, Baltimore, MD 21202", "24-C-26-003970", "Equity Presentment Docket"),
    CounterpartyContact("13f-dc-bankruptcy", "Federal Court Intake", "U.S. District Court (D.C.)", "Bankruptcy Clerk", "Subchapter V Division", "dcd_intake@dcd.uscourts.gov", "(202) 354-3000", "333 Constitution Ave N.W., Washington, D.C. 20001", "Case 24-2383", "Bankruptcy Estate Admin"),
    CounterpartyContact("13f-md-comptroller", "State Unclaimed Property", "Comptroller of Maryland", "Unclaimed Property Division", "Escheated Asset Settlement Office", "unclaimed@marylandcomp.gov", "(410) 767-1700", "7 St. Paul St, Ste 320, Baltimore, MD 21202", "Claim #3-0569-00431", "Md. Com. Law § 17-319"),
  )

  val ukParliamentBaseline: List<ParliamentContact> = listOf(
    ParliamentContact("uk-hc-enq", "House of Commons Enquiry Service", "House of Commons", "Institutional", "Official Public Enquiries (SW1A 0AA)", "hcenquiries@parliament.uk", "020 7219 4272", "House of Commons, London SW1A 0AA", "https://www.parliament.uk/", "Verified Institutional"),
    ParliamentContact("uk-hc-press", "Commons Media Relations / Press Office", "Press / Media", "Institutional", "Chamber & Corporate Press Desk", "commonspressoffice@parliament.uk", "+44 207 219 0969", "House of Commons, London SW1A 0AA", "https://www.parliament.uk/", "Verified Institutional"),
    ParliamentContact("uk-hc-lib", "House of Commons Library (Knowledge Exchange)", "House of Commons", "Institutional", "Briefings & Expert Introductions", "keu@parliament.uk", "", "House of Commons Library, London SW1A 0AA", "https://www.parliament.uk/", "Verified Institutional"),
    ParliamentContact("uk-sc-home", "Home Affairs Select Committee", "Select Committee", "Institutional", "Departmental Scrutiny", "homeaffcom@parliament.uk", "020 7219 3276", "7 Millbank, London SW1P 3JA", "https://committees.parliament.uk/", "Verified Committee"),
    ParliamentContact("uk-hl-enq", "House of Lords Enquiry Service", "House of Lords", "Institutional", "Official Public Enquiries", "hlinfo@parliament.uk", "020 7219 3107", "House of Lords, London SW1A 2TT", "https://www.parliament.uk/", "Verified Institutional"),
    ParliamentContact("uk-hl-member", "House of Lords Member Forwarding", "House of Lords", "Institutional", "Sitting Peers Routing", "contactholmember@parliament.uk", "020 7219 3107", "House of Lords, London SW1A 0AA", "https://www.parliament.uk/", "Verified Institutional"),
    ParliamentContact("uk-hl-jha", "Lords Justice & Home Affairs Committee", "Select Committee", "Institutional", "Lords Scrutiny Committee", "HLJusticeHomeAffairs@parliament.uk", "", "House of Lords, London SW1A 0AA", "https://committees.parliament.uk/", "Verified Committee"),
  )

  fun exportProtocolBriefMarkdown(
    quantSuite: QuantSuiteOutput?,
    blocks: List<ProtocolBlock>,
  ): String = buildString {
    appendLine("# Meridian Protocol Interoperability & OSI-P Audit Export")
    appendLine()
    if (quantSuite != null) {
      appendLine("## 31-Algorithm Suite (${quantSuite.instrumentLabel})")
      appendLine("- Notional: ${CusipAndQuantEngine.fmtUsd(quantSuite.notionalUsd)}")
      appendLine("- Coupon: ${CusipAndQuantEngine.fmtPct(quantSuite.couponPct, 3)} | Volatility: ${CusipAndQuantEngine.fmtPct(quantSuite.annualizedVolPct, 2)}")
      appendLine("- Suite Digest SHA-256: `${quantSuite.suiteDigestSha256}`")
      appendLine()
      appendLine("| ID | Module | Algorithm | Output | Status |")
      appendLine("|---|---|---|---|---|")
      quantSuite.results.forEach { r ->
        appendLine("| ${r.id} | ${r.module} | ${r.name} | ${r.formattedValue} | ${r.status} |")
      }
      appendLine()
    }
    appendLine("## Sealed SHA-256 Protocol Vault Blocks (${blocks.size})")
    blocks.sortedBy { it.blockIndex }.forEach { b ->
      appendLine("- **Block #${b.blockIndex}** [${b.parsedStandard.label}] ${b.instrumentSymbol}: `${b.blockHash.take(16)}…` — ${b.summary}")
    }
  }

  fun exportCounterpartiesCsv(contacts: List<CounterpartyContact>): String = buildString {
    appendLine("Category,Entity_Name,Individual_Name,Title_Role,Email,Phone,Filing_Number,Reference")
    contacts.forEach { c ->
      appendLine(
        listOf(c.category, c.entityName, c.individualName, c.titleRole, c.email, c.phone, c.filingNumber, c.referenceDoc)
          .joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" }
      )
    }
  }
}
