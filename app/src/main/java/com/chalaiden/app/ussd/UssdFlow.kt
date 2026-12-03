package com.chalaiden.app.ussd

/** One exchange in a `*247#` session, in the order bKash asks for it. */
sealed interface Step {
    /**
     * Pick a menu entry by its label, so a reordered menu still works. [match]: a looser test for a label bKash
     * words differently over time ("Cirkle (Airtel)"). [optional]: asked only sometimes; when the menu doesn't
     * offer it, the step is skipped and the same screen goes to the next step.
     */
    data class Pick(val label: String, val match: Regex? = null, val optional: Boolean = false) : Step

    /** Answer a prompt whose last line matches [prompt]. */
    data class Answer(val prompt: Regex, val value: String, val describe: String) : Step

    /** bKash's confirmation screen ending in "Enter Menu PIN…". The user takes over here. */
    data object Pin : Step
}

enum class FlowKind { Payment, SendMoney, CashOut, Balance, Recharge }

/**
 * The operators bKash's Mobile Recharge menu lists (Grameenphone SIM, 2026-12-03): 1 Robi, 2 Cirkle (Airtel),
 * 3 Banglalink, 4 Grameenphone, 5 Teletalk. [prefixes]: who a number belongs to unless it was moved to another
 * operator. [whichNumber]: the menu asks "1. My Number / 2. Enter Other Number" after Prepaid (seen on Airtel).
 */
enum class Operator(
    val label: String,
    val match: Regex,
    val prefixes: List<String>,
    /** MCC-MNC, as [Sim.network] has it. */
    val network: String,
    val whichNumber: Boolean = false,
) {
    Grameenphone("Grameenphone", Regex("grameen", RegexOption.IGNORE_CASE), listOf("013", "017"), "47001"),
    Robi("Robi", Regex("^robi", RegexOption.IGNORE_CASE), listOf("018"), "47002", whichNumber = true),
    Airtel("Cirkle (Airtel)", Regex("airtel|cirkle", RegexOption.IGNORE_CASE), listOf("016"), "47007", whichNumber = true),
    Banglalink("Banglalink", Regex("banglalink", RegexOption.IGNORE_CASE), listOf("019", "014"), "47003"),
    Teletalk("Teletalk", Regex("teletalk", RegexOption.IGNORE_CASE), listOf("015"), "47004");

    companion object {
        /** By the number's prefix; a number moved to another operator keeps its old prefix, so this is a guess. */
        fun forNumber(number: String): Operator? = entries.firstOrNull { op -> op.prefixes.any { number.startsWith(it) } }

        /** By a SIM's carrier name as Android reports it ("Grameenphone", "Robi Axiata", "Airtel"…). */
        fun forCarrier(name: String): Operator? = entries.firstOrNull { it.match.containsMatchIn(name.trim()) }

        /** A SIM's operator: by its network code, which is fixed, else by the name the phone shows. */
        fun forSim(sim: Sim): Operator? = entries.firstOrNull { it.network == sim.network } ?: forCarrier(sim.carrier)
    }
}

data class UssdFlow(
    val kind: FlowKind,
    val steps: List<Step>,
    val recipient: String? = null,
    val amount: String? = null,
    val reference: String? = null,
    /** How the shop's card groups [recipient]'s digits (e.g. 5-3-3), for display only; null for the usual 3-4-4. */
    val groups: List<Int>? = null,
    /** A recharge's operator and whether the line is postpaid. */
    val operator: Operator? = null,
    val postpaid: Boolean = false,
)

object Flows {
    const val CODE = "*247#"

    /**
     * Sent when the user leaves the reference empty (bKash requires one), and hidden wherever bKash echoes it.
     * Fixed, so it can be recognised; short, letters and digits only, because bKash rejects symbols
     * ("<no-reference>" came back invalid); and it says where the payment came from.
     */
    const val DEFAULT_REFERENCE = "ChalaiDen"

    /**
     * Characters bKash takes in a reference and `input text` can type: ASCII letters, digits and
     * spaces. Anything else is dropped as the user types.
     */
    fun cleanReference(input: String): String =
        input.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == ' ' }.trimStart().take(20)

    /** True for the placeholder above, however bKash echoes it back. */
    fun isDefaultReference(value: String?): Boolean = value?.trim().equals(DEFAULT_REFERENCE, ignoreCase = true)

    private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    fun payment(merchant: String, amount: String, reference: String?): UssdFlow {
        val ref = reference?.takeIf { it.isNotBlank() } ?: DEFAULT_REFERENCE
        return UssdFlow(
            kind = FlowKind.Payment,
            steps = listOf(
                Step.Pick("Payment"),
                Step.Answer(rx("merchant.*account no"), merchant, "Entering shop number"),
                Step.Answer(rx("enter amount"), amount, "Entering amount"),
                Step.Answer(rx("enter reference"), ref, "Adding reference"),
                Step.Pin,
            ),
            recipient = merchant, amount = amount, reference = ref,
        )
    }

    fun sendMoney(receiver: String, amount: String, reference: String?): UssdFlow {
        val ref = reference?.takeIf { it.isNotBlank() } ?: DEFAULT_REFERENCE
        return UssdFlow(
            kind = FlowKind.SendMoney,
            steps = listOf(
                Step.Pick("Send Money"),
                Step.Answer(rx("receiver.*account no"), receiver, "Entering receiver number"),
                Step.Answer(rx("enter amount"), amount, "Entering amount"),
                Step.Answer(rx("enter reference"), ref, "Adding reference"),
                Step.Pin,
            ),
            recipient = receiver, amount = amount, reference = ref,
        )
    }

    /** Cash out at an agent (Grameenphone, 2026-11-05): Cash Out → From Agent → agent number → amount → PIN. */
    fun cashOut(agent: String, amount: String): UssdFlow = UssdFlow(
        kind = FlowKind.CashOut,
        steps = listOf(
            Step.Pick("Cash Out"),
            Step.Pick("From Agent"),
            Step.Answer(rx("agent.*account no"), agent, "Entering agent number"),
            Step.Answer(rx("enter amount"), amount, "Entering amount"),
            Step.Pin,
        ),
        recipient = agent, amount = amount,
    )

    /**
     * Mobile recharge (Grameenphone SIM, 2026-12-03): Mobile Recharge → operator → Prepaid/Postpaid →
     * ("Enter Other Number", Airtel) → "Enter Grameenphone Mobile No:" → a promo line over "Enter Recharge
     * Amount:" → "Mobile Recharge / To: … / Amount: Tk 20 / … / Enter Menu PIN to confirm:". The offers, packs
     * and auto-recharge entries are left alone.
     */
    fun recharge(number: String, amount: String, operator: Operator, postpaid: Boolean): UssdFlow = UssdFlow(
        kind = FlowKind.Recharge,
        steps = listOf(
            Step.Pick("Mobile Recharge"),
            Step.Pick(operator.label, match = operator.match),
            Step.Pick(if (postpaid) "Postpaid" else "Prepaid"),
            Step.Pick("Enter Other Number", optional = true),
            Step.Answer(rx("mobile no|number"), number, "Entering mobile number"),
            Step.Answer(rx("amount"), amount, "Entering amount"),
            Step.Pin,
        ),
        recipient = number, amount = amount, operator = operator, postpaid = postpaid,
    )

    fun balance(): UssdFlow = UssdFlow(
        kind = FlowKind.Balance,
        steps = listOf(
            Step.Pick("My bKash"),
            Step.Pick("Check Balance"),
            Step.Pin,
        ),
    )
}
