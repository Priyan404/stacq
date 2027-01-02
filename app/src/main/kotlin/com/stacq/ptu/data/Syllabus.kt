package com.stacq.ptu.data

import java.util.Calendar

// Plain Kotlin without Android in it: the bulk uploader on a computer uses this file too.
//
// The subjects of every course, from the curricula PTU publishes at
// sites.google.com/ptuniv.edu.in/ptudeanacademics/curriculum (read on 1 January 2027).
// A line is the semester (0 if it is not fixed), a star if it has no question paper or a plus if it is one to choose from, the code and the name.

/** One curriculum of a course, for students who joined in [from] or later. */
class Curriculum(val course: String, val from: Int, lines: String) {
    class Line(val sem: Int, val asked: Boolean, val chosen: Boolean, val code: String, val name: String)
    val lines: List<Line> = lines.trim().lines().map { l ->
        val (at, code, name) = l.split(' ', limit = 3)
        Line(at.trimEnd('*', '+').toInt(), !at.endsWith('*'), at.endsWith('+'), code, name)
    }
}

/** Newest first within a course. */
val curricula: List<Curriculum> by lazy {
    listOf(
        Curriculum("Computer Science and Engineering", 2024, N_CSE),
        Curriculum("Computer Science and Engineering", 2020, O_CSE),
        Curriculum("Information Technology", 2024, N_IT),
        Curriculum("Information Technology", 2020, O_IT),
        Curriculum("Artificial Intelligence and Data Science", 2026, N_AIDS),
        Curriculum("Electronics and Communication", 2024, N_ECE),
        Curriculum("Electronics and Communication", 2020, O_ECE),
        Curriculum("Electrical and Electronics", 2024, N_EEE),
        Curriculum("Electrical and Electronics", 2020, O_EEE),
        Curriculum("Electronics and Instrumentation", 2024, N_EIE),
        Curriculum("Electronics and Instrumentation", 2020, O_EIE),
        Curriculum("Mechanical", 2024, N_MECH),
        Curriculum("Mechanical", 2020, O_MECH),
        Curriculum("Mechatronics", 2024, N_MCT),
        Curriculum("Mechatronics", 2020, O_MCT),
        Curriculum("Civil", 2024, N_CIVIL),
        Curriculum("Civil", 2020, O_CIVIL),
        Curriculum("Chemical", 2024, N_CHEM),
        Curriculum("Chemical", 2020, O_CHEM),
        Curriculum("MCA", 2026, P_MCA),
        Curriculum("MCA", 2020, P_MCAO),
        Curriculum("M.Sc", 2026, P_MSC),
        Curriculum("M.Sc", 2019, P_MSCO),
        Curriculum("MBA", 2020, P_MBA),
        Curriculum("M.Tech", 2020, P_MTECH),
    )
}

/** The year the students now in a semester joined. A college year starts in July. */
private fun joined(sem: Int, now: Calendar): Int = now.get(Calendar.YEAR) - (if (now.get(Calendar.MONTH) >= Calendar.JULY) 0 else 1) - (sem - 1) / 2

/** The curriculum the students now in this semester follow. */
private fun followed(course: String, sem: Int, now: Calendar): Curriculum? = joined(sem, now).let { y -> curricula.find { it.course == course && it.from <= y } }

/** What everyone is taught now, as semester, code and name. Only subjects with a question paper; electives are not, as not every one is held each year. */
fun syllabus(course: String, now: Calendar = Calendar.getInstance()): List<Triple<Int, String, String>> =
    (1..semesters(course)).flatMap { sem -> followed(course, sem, now)?.lines.orEmpty().filter { it.sem == sem && it.asked && !it.chosen }.map { Triple(sem, it.code, it.name) } }

/** The subjects of a course with a question paper: as listed by whoever runs Stacq, and from the curriculum where they have listed none. */
fun official(course: String, listed: List<Triple<Int, String, String>> = emptyList()): List<Triple<Int, String, String>> =
    syllabus(course).filter { s -> listed.none { it.first == s.first } } + listed

/** In which semesters a course has each of its subjects now, by root. More than one while students of two curricula study side by side. */
private val places = java.util.concurrent.ConcurrentHashMap<String, Map<String, List<Curriculum.Line>>>()

private fun Paper.seats(course: String): List<Int> {
    if (this.course != EVERYONE && this.course != course) return emptyList()
    val now = places.getOrPut(course) {
        val now = Calendar.getInstance()
        (1..semesters(course)).flatMap { s -> followed(course, s, now)?.lines.orEmpty().filter { it.sem == s } }.groupBy { root(it.name, course) }
    }
    // An elective is held when there are students for it, so its papers stay in the semester they name.
    return now[root(subject, course)].orEmpty().filter { this.course == EVERYONE || !it.chosen }.map { it.sem }
}

/**
 * The paper in the semester where [course] has its subject now. A subject everyone has comes in the first semester for
 * some branches and in the second for others, and a new curriculum moves subjects about.
 */
fun Paper.placed(course: String): Paper = seats(course).let { at -> if (at.isEmpty() || sem in at) this else copy(sem = at[0]) }

/** The same in each of the semesters that has it now: an older paper is there for those of the old curriculum and of the new one. */
fun Paper.everyplace(course: String): List<Paper> = placed(course).let { p -> listOf(p) + seats(course).distinct().filter { it != p.sem }.map { p.copy(sem = it) } }

/** All papers of [course], in every semester where they belong. */
fun List<Paper>.across(course: String): List<Paper> = filter { it.course == course || it.course == EVERYONE }.flatMap { it.everyplace(course) }

private fun same(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

/** The years a subject can have been examined in, as its curriculum came and went. All of them if no curriculum has it. */
fun examined(course: String, sem: Int, name: String, code: String): IntRange {
    val all = curricula.filter { it.course == course }
    // Its years under an older name, code or semester count too.
    val has = all.mapNotNull { c ->
        (c.lines.find { it.sem == sem && (code.isNotEmpty() && it.code == code || same(it.name) == same(name)) } ?: c.lines.find { it.sem > 0 && it.asked && !it.chosen && root(it.name, course) == root(name, course) })?.let { c.from to it.sem }
    }
    if (has.isEmpty()) return 0..9999
    val (last, at) = has.maxBy { it.first }
    val next = all.filter { it.from > last }.minOfOrNull { it.from }
    return has.minOf { (from, s) -> from + s / 2 }..(if (next == null) 9999 else next + at / 2 - 1)
}

/** Whether a subject was in the curriculum followed by those examined in [year]. */
internal fun Known.current(year: Int): Boolean =
    from == 0 || year == 0 || curricula.filter { it.course == course && it.from <= year - (if (sem > 0) sem else 6) / 2 }.maxOfOrNull { it.from } == from

/** Every subject of every curriculum, for reading papers and choosing from. Those now taught come first. */
val everySubject: List<Known> by lazy { curricula.sortedByDescending { it.from }.flatMap { c -> c.lines.map { Known(it.name, it.code, c.course, it.sem, c.from, it.asked) } } }

/** The code a subject had in [year]. A code is only right for the years of its curriculum; empty if that one is not known. */
fun codeIn(year: Int, name: String, code: String, course: String): String {
    val those = everySubject.filter { it.code == code }
    if (those.isEmpty() || those.any { it.current(year) }) return code
    return everySubject.filter { (course == EVERYONE && it.name.equals(name, true) || it.course == course && root(it.name, course) == root(name, course)) && it.current(year) }.map { it.code }.distinct().singleOrNull().orEmpty()
}

/** Whether all of B.Tech has a subject that [has] have in this semester. A course too young to have had the semester does not count. */
internal fun everywhere(has: Collection<String>, sem: Int, year: Int): Boolean = programmes[0].branches.all { b ->
    b in has || curricula.filter { it.course == b }.none { c -> c.from <= (if (year == 0) 9999 else year - sem / 2) && c.lines.any { it.sem == sem } }
}

/** The course a subject belongs to for this student: everyone's if all of B.Tech has it in the same semester. */
fun shared(name: String, own: String): Pair<String, Int>? {
    val has = everySubject.filter { it.name.equals(name, true) }
    val tech = has.filter { k -> programmes[0].branches.contains(k.course) && k.current(thisYear()) }
    val sem = tech.map { it.sem }.distinct().singleOrNull()
    return if (sem != null && everywhere(tech.map { it.course }, sem, thisYear())) EVERYONE to sem else has.find { it.course == own && it.sem > 0 }?.let { own to it.sem }
}

private const val N_CSE = """
1 MAUC101 Mathematics I
1 CSUC103 Fundamentals of Computer Organization
1 CYUC101 Chemistry
1 CSUC101 Programming for Problem Solving
1 HSUA101 English for Communication
1* GEUS102 Basic Engineering Skills Laboratory II
1* GEUV102 Essence of Indian Traditional Knowledge
1* CYUC102 Chemistry Laboratory
1* CSUC102 Computer Programming Laboratory
2 MAUC102 Mathematics II
2 CSUC104 Software Engineering
2 PHUC101 Physics
2 MEUC101 Engineering Graphics
2 HSUA102 Professional English
2* GEUS101 Basic Engineering Skills Laboratory I
2* GEUV101 NSS, Yoga and Health
2* PHUC102 Physics Laboratory
3 CSUC105 Operating Systems
3 CSUC106 Data Structures
3 CSUC107 Python Programming
3 ECUC130 Fundamentals of VLSI System
3 HSUA103 Entrepreneurship
3* GEUV104 Universal Human Values
3* CSUC108 Operating Systems Laboratory
3* CSUC109 Data Structures Laboratory
3* ECUC131 VLSI System Laboratory
4 MAUC103 Probability and Statistics
4 CSUC110 Design and Analysis of Algorithms
4 CSUC111 Database Systems
4 CSUC112 Object Oriented Programming Languages
4* GEUV103 Environmental Education
4* CSUC113 Design and Analysis of Algorithms Laboratory
4* CSUC114 Database Systems Laboratory
4* CSUC115 Object Oriented Programming Languages Laboratory
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 CSUC116 Computer Networks
5 CSUC117 Microprocessors and Microcontrollers
5 CSUC118 Mobile Application Development
5 HSUA105 Industrial Economics and Management
5* CSUC119 Computer Networks Laboratory
5* CSUC120 Microprocessors and Microcontrollers Laboratory
5* CSUC121 Mobile Application Laboratory
6 CSUC122 Artificial Intelligence and Machine Learning
6 CSUC123 Full Stack Development
6 CSUC124 Principles of Cyber Security
6* CSUC125 Artificial Intelligence and Machine Learning Laboratory
6* CSUC126 Full Stack Development Laboratory
6* CSUC127 Security Tools Laboratory
6* CSUC128 Internship
7 CSUC129 Deep Learning
7 CSUC130 High Performance Computing
7 CSUC131 Automata Theory and Compiler Design
7* CSUC132 Mini Project
7* CSUC133 Comprehensive Viva
7* CSUC134 Deep Learning Laboratory
7* CSUC135 High Performance Computing Laboratory
8* CSUC136 Project Work
0 CSUH101 Advanced Data Structures and Algorithms
0 CSUH102 Human Machine Interaction
0 CSUH103 Quantum Algorithms and Cryptography
0 CSUH104 Next Generation Artificial Intelligence
5+ CSUE101 Platform Technologies
5+ CSUE102 Cloud and Fog Computing
5+ CSUE103 Digital Image Processing
5+ CSUE104 Data Warehousing and Data Mining
5+ CSUE105 Software Design and Testing
5+ CSUE106 Internet of Things and Applications
6+ CSUE107 DevOps Principles and Practices
6+ CSUE108 Data Science and Analytics
6+ CSUE109 Cryptography and Network Security
6+ CSUE110 Blockchain Technologies
6+ CSUE111 Natural Language Processing
6+ CSUE112 Recommendation Systems
7+ CSUE113 Social Network Analytics
7+ CSUE114 Advanced Software Design
7+ CSUE115 Next Generation Computing
7+ CSUE116 Digital Forensic
7+ CSUE117 Bio-Inspired Computing
7+ CSUE118 Generative AI
0+ CSUN101 Principles of Operating Systems
0+ CSUN102 Algorithm Design Techniques
0+ CSUN103 Fundamentals of Networking and Security
0+ CSUN104 Internet Programming
0+ CSUN105 Principles of Database Systems
0+ CSUN106 Fundamentals of Data Science and Analytics
0+ CSUN107 Programming Basics with Python
0+ CSUN108 Fundamentals of Machine Learning
"""

private const val O_CSE = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 PH201 Physics
1 CY201 Chemistry
1 HS201 English for Communication
1* ME201 Workshop and Manufacturing Practice
1* PH202 Physics Laboratory
1* CY202 Chemistry Laboratory
2 MA202 Mathematics II
2 EE201 Basic Electrical Engineering
2 CS201 Programming for Problem Solving
2 ME202 Engineering Graphics and Computer Aided Drawing
2* CE201 Environmental Science
2* EE202 Basic Electrical Engineering Laboratory
2* CS202 Programming Laboratory
3 SH201 Biology for Engineers
3 EC235 Electronic Devices and Digital Systems
3 CS203 Computer Organization and Architecture
3 CS204 Data Structures
3 CS205 Object Oriented Programming Languages
3* EC236 Electronic Devices and Digital Systems Laboratory
3* CS206 Data Structures Laboratory
3* CS207 Object Oriented Programming Languages Laboratory
3* SH202 Indian Constitution
4 MA206 Mathematics for Computing
4 CS208 Operating Systems
4 CS209 Design and Analysis of Algorithms
4 CS210 Database Management Systems
4 CS211 Software Engineering
4* CS212 Operating System Laboratory
4* CS213 Design and Analysis of Algorithms Laboratory
4* CS214 Database Management Systems Laboratory
5 HS202 Industrial Economics and Management
5 CS215 Platform Technologies
5 CS216 Computer Networks
5 CS217 Automata Theory and Compiler Design
5* CS218 Platform Technologies Laboratory
5* CS219 Computer Networks Laboratory
5* SH203 Essence of Indian Traditional Knowledge
6 EP201 Entrepreneurship
6 CS220 Microprocessors and Microcontrollers
6 CS221 Web Technologies
6 CS222 Information Security
6* CS223 Microprocessors and Microcontrollers Laboratory
6* CS224 Web Technologies Laboratory
7 CS225 Artificial Intelligence
7 CS226 Parallel and Distributed Systems
7 CS227 Data Science Essentials
7* CS228 Artificial Intelligence Laboratory
7* CS229 Seminar
7* CS230 Professional Ethics
8* CS231 Comprehensive Test
8* CS232 Internship
8* CS233 Project Work
0 CSH01 Human Computer Interaction
0 CSM01 Data Structures and Algorithms
0 CSH02 Advanced Data Structure and Algorithms
0 CSM02 Principles of Operating Systems
0 CSH03 Advanced Software Design
0 CSM03 Principles of Database Management
0 CSH04 Advanced Security Concepts
0 CSM04 Internet Programming
0 CSH05 Deep Learning
0 CSM05 Network Technology
5+ CSY01 Graphics and Image Processing
5+ CSY02 Software Design and Testing
5+ CSY03 Python Programming
6+ CSY04 Data Warehousing and Data Mining
6+ CSY05 Internet of Things
6+ CSY06 Mobile Application Development
6+ CSY07 Mobile Communication and Computing
7+ CSY08 Embedded Systems
7+ CSY09 Cloud Computing
7+ CSY10 Machine Learning
7+ CSY11 Business Intelligence
0+ CSO01 Introduction to Python Programming
0+ CSO02 Java Programming
0+ CSO03 Fundamentals of RDBMS
0+ CSO04 Essentials of Mobile Application Development
0+ CSO05 Introduction to Data Science
"""

private const val N_IT = """
1 MAUC101 Mathematics I
1 ITUC101 Information Technology Essentials
1 CYUC101 Chemistry
1 CSUC101 Programming for Problem Solving
1 HSUA101 English for Communication
1* GEUS102 Basic Engineering Skills Laboratory II
1* GEUV102 Essence of Indian Traditional Knowledge
1* CYUC102 Chemistry Laboratory
1* CSUC102 Computer Programming Laboratory
2 MAUC102 Mathematics II
2 ITUC102 Digital System Design
2 PHUC101 Physics
2 MEUC101 Engineering Graphics
2 HSUA102 Professional English
2* GEUS101 Basic Engineering Skills Laboratory I
2* GEUV101 NSS, Yoga and Health
2* PHUC102 Physics Laboratory
3 ITUC103 Data Structures
3 ITUC104 Object Oriented Programming using C++ and Java
3 ITUC105 Operating Systems
3 ITUC106 Computer Architecture
3 HSUA103 Entrepreneurship
3* GEUV104 Universal Human Values
3* ITUC107 Data Structures Lab
3* ITUC108 Object Oriented Programming Lab (C++ and Java)
3* ITUC109 Operating Systems Lab
4 MAUC107 Mathematics for Computing
4 ITUC110 Design and Analysis of Algorithms
4 ITUC111 Computer Networks
4 ITUC112 Information Coding Techniques
4* GEUV103 Environmental Education
4* ITUC113 Design and Analysis of Algorithms Lab
4* ITUC114 Computer Networks Lab
4* ITUC115 Python Programming Lab
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 ITUC116 Software Engineering
5 ITUC117 Database Management Systems
5 ITUC118 Web Essentials
5 HSUA105 Industrial Economics and Management
5* ITUC119 Mobile Application Development Lab
5* ITUC120 Database Management Systems Lab
5* ITUC121 Web Essentials Lab
6 ITUC122 Data Mining and Data Warehousing
6 ITUC123 Information Security
6 ITUC124 Artificial Intelligence and Machine Learning
6* ITUC125 Data Mining and Data Analytics Lab
6* ITUC126 Artificial Intelligence and Machine Learning Lab
6* ITUC127 Data Visualization Lab
6* ITUC128 Internship
7 ITUC129 Full Stack Web Development
7 ITUC130 Deep Learning
7 ITUC131 Automata and Compiler Design
7* ITUC132 Mini Project
7* ITUC133 Full Stack Web Development Lab
7* ITUC134 Comprehensive Viva
8* ITUC135 Project Work
0 ITUH101 Foundations of Data Science
0 ITUH102 Data Engineering Principles
0 ITUH103 Multi-biometrics
0 ITUH104 Software Defined Networks
5+ ITUE101 Internet of Things
5+ ITUE102 Object Oriented Analysis and Design
5+ ITUE103 Business Intelligence
5+ ITUE104 Soft Computing
5+ ITUE105 Wireless Networking and Mobile Communication
6+ ITUE106 Cloud Computing
6+ ITUE107 DevOps
6+ ITUE108 IT Operations and Management
6+ ITUE109 UI & UX Design
6+ ITUE110 Privacy and Security in Online Social Media
7+ ITUE111 Ethical Hacking
7+ ITUE112 Generative AI
7+ ITUE113 Big Data Analytics
7+ ITUE114 Cognitive Science
7+ ITUE115 Blockchain Technologies
0+ ITUN101 Data Structures and Algorithms
0+ ITUN102 Database Systems
0+ ITUN103 Applied Data Science using Python
0+ ITUN104 Introduction to Machine Learning
0+ ITUN105 Java and Internet Programming
0+ ITUN106 IoT and Python Programming
0+ ITUN107 Web Design and Development
0+ ITUI101 Digital Marketing
0+ ITUI102 Business Process
0+ ITUI103 Social Network Analysis
0+ ITUI104 Industry 4.0 with Industrial IoT
"""

private const val O_IT = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 PH201 Physics
1 CY201 Chemistry
1 HS201 English for Communication
1* ME201 Workshop and Manufacturing Practice
1* PH202 Physics Laboratory
1* CY202 Chemistry Laboratory
2 MA202 Mathematics II
2 EE201 Basic Electrical Engineering
2 CS201 Programming for Problem Solving
2 ME202 Engineering Graphics and Computer Aided Drawing
2* CE201 Environmental Science
2* EE202 Basic Electrical Engineering Laboratory
2* CS202 Programming Laboratory
3 EC233 Electronic Circuits
3 IT201 Digital System Design
3 IT202 Data Structures
3 IT203 Object Oriented Programming using C++ & Java
3 SH201 Biology for Engineers
3* IT204 Digital Laboratory
3* IT205 Data Structures Laboratory
3* IT206 Object Oriented Programming Laboratory (C++ & Java)
3* SH202 Indian Constitution
4 MA206 Mathematics for Computing
4 IT207 Operating Systems
4 IT208 Computer Architecture
4 IT209 Microprocessors and Applications
4 IT210 Design and Analysis of Algorithms
4* IT211 Operating Systems Laboratory with UNIX / Linux
4* IT212 Microprocessor Laboratory
4* IT213 Design and Analysis of Algorithms Laboratory
5 IT214 Database Management System
5 IT215 Resource Management and Graph Theory
5 IT216 Computer Networks
5 IT217 Information Coding Techniques
5* IT218 Database Management System Laboratory
5* IT219 Computer Networks Laboratory
5* IT220 Information Coding Techniques Laboratory
5* SH203 Essence of Indian Traditional Knowledge
6 IT221 Software Engineering
6 IT222 Automata and Formal Languages
6 IT223 Web Technology
6 EP201 Entrepreneurship
6* IT224 Web Technology Laboratory
6* IT225 Software Engineering Laboratory
7 IT226 Artificial Intelligence
7 HS202 Industrial Economics and Management
7* IT227 Artificial Intelligence Laboratory
7* IT228 Seminar
7* IT229 Mini Project
7* IT230 Professional Ethics
8* IT231 Comprehensive Test
8* IT232 Internship
8* IT233 Project Work
0 ITH01 Programming Paradigms
0 ITM01 Data Structures and Algorithms
0 ITH02 Advanced Data Structures
0 ITM02 Java and Internet Programming
0 ITH03 Biometrics
0 ITH04 Advanced Java Programming
0 ITM04 Information Systems and Organization
0 ITH05 Introduction to Data Science
0 ITM05 IoT and Python Programming
5+ ITY01 Compiler Design
5+ ITY02 Object Oriented Analysis and Design
5+ ITY03 Introduction to Business Intelligence
5+ ITY04 Computer Hardware and Troubleshooting
6+ ITY05 C# and .NET Programming
6+ ITY06 Real-time Systems
6+ ITY07 Mobile Computing
6+ ITY08 Image Processing
6+ ITY09 Cloud Computing
6+ ITY10 Internet of Things
7+ ITY11 Big Data Analytics
7+ ITY12 Software Project Management
7+ ITY13 Data Mining and Data Warehousing
7+ ITY14 Distributed Computing
7+ ITY15 Information Security
7+ ITY16 Introduction to Machine Learning
0+ ITO01 Business Process
0+ ITO02 Object Oriented Software Engineering
0+ ITO03 Introduction to Operating Systems
0+ ITO04 Introduction to Database
0+ ITO05 Web Engineering
"""

// PTU has published the first year so far.
private const val N_AIDS = """
1 MAUC101 Mathematics I
1 ADUC101 Essentials of Artificial Intelligence and Data Science
1 PHUC101 Physics
1 MEUC101 Engineering Graphics
1 HSUA101 English for Communication
1* GEUS101 Basic Engineering Skills Laboratory I
1* GEUV101 NSS, Yoga and Health
1* PHUC102 Physics Laboratory
2 MAUC102 Mathematics II
2 ADUC102 Digital Principles and Computer Organization
2 CYUC101 Chemistry
2 CSUC101 Programming for Problem Solving
2 HSUA102 Professional English
2* GEUS102 Basic Engineering Skills Laboratory II
2* GEUV102 Essence of Indian Traditional Knowledge
2* CYUC102 Chemistry Laboratory
2* CSUC102 Computer Programming Laboratory
"""

private const val N_ECE = """
1 MAUC101 Mathematics I
1 ECUC101 Electronic Devices and Circuits
1 PHUC101 Physics
1 MEUC101 Engineering Graphics
1 HSUA101 English for Communication
1* GEUS101 Basic Engineering Skills Laboratory I
1* GEUV101 NSS, Yoga and Health
1* PHUC102 Physics Laboratory
2 MAUC102 Mathematics II
2 ECUC102 Analog Communication
2 CYUC101 Chemistry
2 CSUC101 Programming for Problem Solving
2 HSUA102 Professional English
2* GEUS102 Basic Engineering Skills Laboratory II
2* GEUV102 Essence of Indian Traditional Knowledge
2* CYUC102 Chemistry Laboratory
2* CSUC102 Computer Programming Laboratory
3 MAUC105 Probability and Stochastic Processes
3 ECUC103 Circuits and Networks
3 ECUC104 Electronic Circuit Design
3 ECUC105 Digital System Design
3 CSUC137 Data Structures and Object Oriented Programming
3 HSUA103 Entrepreneurship
3* GEUV103 Environmental Education
3* ECUC106 Electronic Devices and Circuit Design Laboratory
3* CSUC138 Data Structures and Object Oriented Programming Laboratory
4 ECUC107 Signals and Systems
4 ECUC108 Control Systems Engineering
4 ECUC109 Electromagnetic Fields and Waveguides
4 ECUC110 Digital Communication
4* GEUV104 Universal Human Values
4* ECUC111 Digital System Design Laboratory
4* ECUC112 Analog and Digital Communication Laboratory
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 ECUC113 Digital Signal Processing
5 ECUC114 VLSI Design
5 ECUC115 Data Communication Networks
5 HSUA105 Industrial Economics and Management
5* ECUC116 Digital Signal Processing Laboratory
5* ECUC117 VLSI Design Laboratory
5* ECUC118 Data Communication Networks Laboratory
6 ECUC119 Microwave and Optical Engineering
6 ECUC120 Embedded System
6 CSUC117 Microprocessors and Microcontrollers
6* ECUC121 Advanced Communication Laboratory
6* ECUC122 Embedded System Laboratory
6* CSUC120 Microprocessors and Microcontrollers Laboratory
6* ECUC123 Internship
7 ECUC124 Wireless Communication
7 ECUC125 Information Theory and Coding
7 ECUC126 Artificial Intelligence and Machine Learning
7* ECUC127 Mini Project
7* ECUC128 Comprehensive Viva
8* ECUC129 Project Work
0 ECUH101 Semiconductor Technology and Design
0 ECUH102 Advanced Digital System Design
0 ECUH103 Simulation of Communication Systems
0 ECUH104 Next Generation Networks
5+ ECUE101 Computer Architecture and Organization
5+ ECUE102 Verilog Programming
5+ ECUE103 Cryptography and Network Security
5+ ECUE104 Medical Electronics and Informatics
6+ ECUE105 Digital Image and Video Processing
6+ ECUE106 Antennas and Wave Propagation
6+ ECUE107 Satellite Communication Systems
6+ ECUE108 Microwave Integrated Circuit Design
7+ ECUE109 Deep Learning
7+ ECUE110 Internet of Everything
7+ ECUE111 Advanced Mobile Communication
7+ ECUE112 Cognitive Radio Networks
0+ ECUN101 Analog and Digital Electronics
0+ ECUN102 Consumer Electronics
0+ ECUN103 Medical Electronics
0+ ECUN104 Embedded System
0+ ECUN105 Analog and Digital Communication
0+ ECUN106 Communication Technologies
0+ ECUN107 Wireless Communication Networks
0+ ECUN108 Industrial IoT
0+ ECUI101 Principles of Sensors and Actuators
0+ ECUI102 IoT Architecture and Protocols
0+ ECUI103 Mobile Adhoc and Wireless Sensor Networks
0+ ECUI104 Edge and Cloud Computing
"""

private const val O_ECE = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 EE201 Basic Electrical Engineering
1 CS201 Programming for Problem Solving
1 ME202 Engineering Graphics And Computer Aided Drawing
1* CE201 Environmental Science
1* EE202 Electrical Engineering Laboratory
1* CS202 Programming Laboratory
2 MA202 Mathematics II
2 PH201 Physics
2 CY201 Chemistry
2 HS201 English for Communication
2* ME201 Workshop and Manufacturing Practice
2* PH202 Physics Laboratory
2* CY202 Chemistry Laboratory
3 MA205 Linear Algebra, Numerical Methods and Random Processes
3 EC201 Circuits and Networks
3 EC202 Electronic Devices and Circuits
3 EC203 Electromagnetic Waves and Fields
3 EC204 Digital System Design
3 CS234 Data Structures and Object Oriented Programming
3* EC205 Electronic Devices and Networks Laboratory
3* CS235 Data Structures and Object Oriented Programming Laboratory
3* SH202 Indian Constitution
4 EC206 Transmission Lines and Waveguides
4 EC207 Electronic Circuit Design
4 EC208 Signals and Systems
4 EC209 Analog Communication
4 SH201 Biology for Engineers
4* EC210 Digital System Design Laboratory
4* EC211 Electronic Circuit Design Laboratory
4* EC212 Analog Communication Laboratory
5 EC213 Digital Signal Processing and DSP Processors
5 EC214 Digital Communication
5 CS236 Microprocessors and Microcontrollers
5 EP201 Entrepreneurship
5* EC215 Digital Signal Processing Laboratory
5* EC216 Digital Communication Laboratory
5* CS237 Microprocessors and Microcontrollers Laboratory
6 EC217 Microwave and Optical Engineering
6 EC218 Data Communication Networks
6 EC219 VLSI Design
6 HS202 Industrial Management and Economics
6* EC220 Microwave and Optical Engineering Laboratory
6* EC221 Data Communication Networks Laboratory
6* EC222 VLSI Design Laboratory
6* SH203 Essence of Indian Traditional Knowledge
7 EC223 Wireless Communication
7 EC224 Information Theory and Coding
7 EC225 Embedded System
7* EC226 Wireless Communication Laboratory
7* EC227 Embedded System Laboratory
7* EC228 Mini Project
7* EC229 Professional Ethics
8* EC230 Comprehensive Test
8* EC231 Internship
8* EC232 Project Work
0 ECH01 Semiconductor Technology and Design
0 ECM01 Electron Devices
0 ECH02 Medical Electronics and Informatics
0 ECM02 Analog and Digital Circuits
0 ECH03 Advanced Digital System Design
0 ECM03 Communication Systems
0 ECH04 Simulation of Communication Systems
0 ECM04 Basic VLSI Design
0 ECH05 Next Generation Networks
0 ECM05 Wireless Communication
4+ ECY01 Random Variable and Random Processes
4+ ECY02 Computer Architecture and Organization
5+ ECY03 Antennas and Wave Propagation
5+ ECY04 Deep Learning
6+ ECY05 Control Systems Engineering
6+ ECY06 Digital Image and Video Processing
6+ ECY07 Wavelet Transforms and its Applications
6+ ECY08 Satellite Communication Systems
7+ ECY09 Microwave Integrated Circuit Design
7+ ECY10 Intelligent Networks
7+ ECY11 Cellular Mobile Communication
7+ ECY12 Mobile Adhoc and Wireless Sensor Networks
7+ ECY13 Optical Networks
7+ ECY14 Cryptography and Network Security
7+ ECY15 LTE Technology and Network Design
7+ ECY16 Cognitive Radio Networks
7+ ECY17 Multimedia Compression
7+ ECY18 Radar and Navigational Aids
0+ ECO01 Consumer Electronics
0+ ECO02 Communication Engineering
0+ ECO03 CMOS VLSI Design
0+ ECO04 Internet of Things
0+ ECO05 Wireless Communication Networks
0+ ECO06 Cyber Security
"""

private const val N_EEE = """
1 MAUC101 Mathematics I
1 EEUC101 Elements of Electrical Engineering
1 CYUC101 Chemistry
1 CSUC101 Programming for Problem Solving
1 HSUA101 English for Communication
1* GEUS102 Basic Engineering Skills Laboratory II
1* GEUV102 Essence of Indian Traditional Knowledge
1* CYUC102 Chemistry Laboratory
1* CSUC102 Computer Programming Laboratory
2 MAUC102 Mathematics II
2 EEUC102 Electronic Devices and Circuits
2 PHUC101 Physics
2 MEUC101 Engineering Graphics
2 HSUA102 Professional English
2* GEUS101 Basic Engineering Skills Laboratory I
2* GEUV101 NSS, Yoga and Health
2* PHUC102 Physics Laboratory
3 MAUC104 Transforms and Partial Differential Equations
3 EEUC103 Electric Circuit Analysis
3 EEUC104 Signals and Systems
3 EEUC105 Analog Electronics
3 EEUC106 DC Machines and Transformers
3 HSUA103 Entrepreneurship
3* GEUV103 Environmental Education
3* EEUC107 Electronic Devices and Circuits Laboratory
3* EEUC108 DC Machines and Transformers Laboratory
4 EEUC109 Control Systems
4 EEUC110 Digital Electronics
4 EEUC111 AC Machines
4 CSUC137 Data Structure and Object Oriented Programming
4* GEUV104 Universal Human Values
4* EEUC112 Digital Electronics Laboratory
4* EEUC113 AC Machines Laboratory
4* CSUC138 Data Structure and Object Oriented Programming Laboratory
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 EEUC114 Power Electronics
5 EEUC115 Linear Integrated Circuits
5 EEUC116 Transmission and Distribution
5 EEUC117 Measurements and Instrumentation
5 HSUA105 Industrial Economics and Management
5* EEUC118 Linear Integrated Circuits Laboratory
5* EEUC119 Measurements and Control Laboratory
6 EEUC120 Power System Analysis
6 EEUC121 Microprocessors and Microcontrollers
6 EEUC122 Artificial Intelligence
6* EEUC123 Microprocessors and Microcontrollers Laboratory
6* EEUC124 Power Electronics Laboratory
6* EEUC125 Internship
7 EEUC126 Power System Operation and Control
7 EEUC127 Protection and Switchgear
7 EEUC128 Solid State Drives
7* EEUC129 Power Systems Laboratory
7* EEUC130 Mini Project
7* EEUC131 Comprehensive Viva
8* EEUC132 Project Work
0 EEUH101 Network Analysis and Synthesis
0 EEUH102 Advanced Control Systems
0 EEUH103 Power Electronics in Power Systems
0 EEUH104 Design and Modelling of Hybrid Energy Systems
5+ EEUE101 Fuzzy Logic and Neural Networks
5+ EEUE102 Digital Signal Processing
5+ EEUE103 Modern Control Theory
5+ EEUE104 Special Electrical Machines
5+ EEUE105 Power Generation Systems
6+ EEUE106 Digital Control Systems
6+ EEUE107 Electric and Hybrid Vehicles
6+ EEUE108 Electrical Safety and Quality Management
6+ EEUE109 Renewable Energy
6+ EEUE110 Utilization of Electrical Energy
6+ EEUE111 Distributed Generation
6+ EEUE112 High Voltage Engineering
7+ EEUE113 Embedded Systems
7+ EEUE114 Electric Power Quality
7+ EEUE115 FACTS Controllers
7+ EEUE116 High Voltage Direct Current Transmission
7+ EEUE117 Power System Restructuring and Deregulation
7+ EEUE118 Smart Grid
7+ EEUE119 Big Data Analytics in Power Systems
0+ EEUN101 Renewable Energy Technologies and Grid Integration
0+ EEUN102 Power Converters for Renewable Energy Systems
0+ EEUN103 Distributed Generation and Energy Storage
0+ EEUN104 Energy Management and Energy Audit
0+ EEUN105 Hybrid Electric Vehicles
0+ EEUN106 Battery Management Systems
0+ EEUN107 Electric Vehicle Power Train
0+ EEUN108 Electric Vehicle Diagnostics System
0+ EEUN109 Fundamentals of Power Systems
0+ EEUN110 Power Markets and Exchanges
0+ EEUN111 Smart System Automation
0+ EEUI101 Sensors and Transducers
0+ EEUI102 Industrial Automation
0+ EEUI103 Internet of Things
0+ EEUI104 Industry 4.0
"""

private const val O_EEE = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 EE201 Basic Electrical Engineering
1 CS201 Programming for Problem Solving
1 ME202 Engineering Graphics and Computer Aided Drawing
1* CE201 Environmental Science
1* EE202 Basic Electrical Engineering Laboratory
1* CS202 Programming Laboratory
2 MA202 Mathematics II
2 PH201 Physics
2 CY201 Chemistry
2 HS201 English for Communication
2* ME201 Workshop and Manufacturing Practice
2* PH202 Physics Laboratory
2* CY202 Chemistry Laboratory
3 MA204 Transforms, Partial Differential Equations and Statistics
3 EE203 Electrical Circuit Analysis
3 EE204 Electromagnetic Fields
3 EE205 Electronic Devices and Circuits
3 EE206 Electrical Machines I
3 EE207 Signals and Systems
3* EE208 Electronics Laboratory I
3* EE209 Electrical Machines Laboratory I
3* SH202 Indian Constitution
4 SH201 Biology for Engineers
4 EE210 Analog Electronics
4 EE211 Pulse and Digital Circuits
4 EE212 Electrical Machines II
4 CS234 Data Structures and Object Oriented Programming
4* EE213 Electronics Laboratory II
4* EE214 Electrical Machines Laboratory II
4* CS235 Data Structures and Object Oriented Programming Laboratory
5 EE215 Analog and Digital Integrated Circuits
5 EE216 Power Electronics
5 EE217 Measurement and Instrumentation
5 EE218 Transmission and Distribution
5 EE219 Control Systems
5 HS202 Industrial Economics and Management
5* EE220 Electronics Laboratory III
5* EE221 Measurement and Control Laboratory
6 EE222 Power System Analysis
6 EE223 Microprocessors and Microcontrollers
6 EP201 Entrepreneurship
6* EE224 Microprocessors and Microcontrollers Laboratory
6* EE225 Power Electronics Laboratory
6* SH203 Essence of Indian Traditional Knowledge
7 EE226 Power System Operation and Control
7 EE227 Protection and Switchgear
7 EE228 Solid State Drives
7* EE229 Power Systems Laboratory
7* EE230 Seminar
7* EE231 Professional Ethics
8* EE232 Comprehensive Test
8* EE233 Internship
8* EE234 Project Work
0 EEH01 Energy Engineering
0 EEM01 Electrical Circuits and Measurements
0 EEH02 Network Analysis and Synthesis
0 EEM02 Analog and Digital Electronics
0 EEH03 Electrical Machine Design
0 EEM03 Electrical Machines and Control
0 EEH04 Advanced Control Systems
0 EEM04 Power Electronics and Drives
0 EEM05 Power Systems Engineering
6+ EEY01 Electrical Safety and Quality Management
6+ EEY02 Digital System Design using VHDL
6+ EEY03 Special Electrical Machines
6+ EEY04 Digital Signal Processing
6+ EEY05 Fuzzy Logic and Neural Networks
6+ EEY06 Modern Control Theory
6+ EEY07 Electric and Hybrid Vehicles
6+ EEY08 Optimization Techniques
7+ EEY09 Smart Grid
7+ EEY10 Renewable Energy
7+ EEY11 Embedded Systems
7+ EEY12 Power Quality
7+ EEY13 High Voltage Direct Current Transmission
7+ EEY14 Digital Control Systems
7+ EEY15 Power System Restructuring and Deregulation
7+ EEY16 High Voltage Engineering
7+ EEY17 Power System Economics
7+ EEY18 Utilization of Electrical Energy
0+ EEO01 Power Generation Systems
0+ EEO02 System Dynamics
0+ EEO03 Fuzzy and Neural Systems
"""

private const val N_EIE = """
1 MAUC101 Mathematics I
1 EIUC101 Fundamentals of Instrumentation
1 CYUC101 Chemistry
1 CSUC101 Programming for Problem Solving
1 HSUA101 English for Communication
1* GEUS102 Basic Engineering Skills Laboratory II
1* GEUV102 Essence of Indian Traditional Knowledge
1* CYUC102 Chemistry Laboratory
1* CSUC102 Computer Programming Laboratory
2 MAUC102 Mathematics II
2 EIUC102 Basics of Industrial Automation and Control
2 PHUC101 Physics
2 MEUC101 Engineering Graphics
2 HSUA102 Professional English
2* GEUS101 Basic Engineering Skills Laboratory I
2* GEUV101 NSS, Yoga and Health
2* PHUC102 Physics Laboratory
3 MAUC104 Transforms and Partial Differential Equations
3 EIUC103 Electric Circuits and Network Analysis
3 EIUC104 Analog Circuit Design
3 EIUC105 Transducers and Measurement Systems
3 HSUA103 Entrepreneurship
3* GEUV103 Environmental Education
3* EIUC106 Analog Circuits Laboratory
3* EIUC107 Transducers and Measurement Systems Laboratory
4 EIUC108 Electrical and Electronics Instruments
4 EIUC109 Signal Processing
4 CSUC137 Data Structure and Object Oriented Programming
4 EIUC110 Control Systems
4 EIUC111 Digital System Design
4* GEUC104 Universal Human Values
4* EIUC112 Simulation Laboratory
4* CSUC138 Data Structure and Object Oriented Programming Laboratory
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 EIUC113 Industrial Instrumentation
5 EIUC114 VLSI Design
5 EIUC115 System Design using 8051 Microcontroller
5 HSUA105 Industrial Economics and Management
5* EIUC116 System Design using 8051 Microcontroller Laboratory
5* EIUC117 VLSI Design Laboratory
5* EIUC118 Instrumentation System Design Laboratory
6 EIUC119 Analytical Instruments
6 EIUC120 Embedded System Design
6 EIUC121 Process Control
6* EIUC122 Process Control Laboratory
6* EIUC123 Embedded System Design Laboratory
6* EIUC124 Virtual Instruments Laboratory
6* EIUC125 Internship
7 EIUC126 PLC & DCS
7 EIUC127 System Design Using Single Board Computer
7 EIUC128 Robotics and Automation
7* EIUC129 Industrial Automation Laboratory
7* EIUC130 System Design Using Single Board Computer Laboratory
7* EIUC131 Mini Project
7* EIUC132 Comprehensive Viva
8* EIUC133 Main Project
0 EIUH101 Design of Sensors and Transducers
0 EIUH102 Measurement Data Analysis
0 EIUH103 Field Instruments for Process Control
0 EIUH104 Advanced Control Systems
5+ EIUE101 Digital Image Processing
5+ EIUE102 Power Plant Instrumentation
5+ EIUE103 Industrial Electronics
5+ EIUE104 Virtual Instrumentation
5+ EIUE105 Instrumentation System Design
6+ EIUE106 Biomedical Instrumentation
6+ EIUE107 Cyber Security in Industrial Automation
6+ EIUE108 Design of Process Control System Components
6+ EIUE109 Applied Soft Computing
6+ EIUE110 Sustainable Instrumentation Design
7+ EIUE111 Fiber Optics and Laser Instrumentation
7+ EIUE112 MEMS
7+ EIUE113 Computer Control of Process
7+ EIUE114 Instrumentation in Petrochemical Industry
7+ EIUE115 Basic Troubleshooting for Instrumentation Engineers
"""

private const val O_EIE = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 PH201 Physics
1 CY201 Chemistry
1 HS201 English for Communication
1* ME201 Workshop and Manufacturing Practice
1* PH202 Physics Laboratory
1* CY202 Chemistry Laboratory
2 MA202 Mathematics II
2 EE201 Basic Electrical Engineering
2 CS201 Programming for Problem Solving
2 ME202 Engineering Graphics and Computer Aided Drawing
2* CE201 Environmental Science
2* EE202 Basic Electrical Engineering Laboratory
2* CS202 Programming Laboratory
3 MA204 Transforms, Partial Differential Equations and Statistics
3 SH201 Biology for Engineers
3 EI201 Circuit Theory
3 EI202 Electronic Circuits
3 EI203 Electronic Design and Fabrication
3 EI204 Digital Logic Theory and Design
3* EI205 Electronic Circuits Lab
3* EI206 Electronic Design and Fabrication Lab
4* SH202 Indian Constitution
4 EI207 Linear Integrated Circuits
4 EI208 Electrical and Electronics Instruments
4 EI209 Transducers and Measurements System
4 CS234 Data Structures and OOPS
4* EI210 Linear and Integrated Circuits Lab
4* CS235 Data Structures and OOPS Lab
4* EI211 Transducers and Measurements System Lab
5 EI213 Industrial Instrumentation
5 EI214 Microprocessors and Applications
5 EI215 Control Systems
5 EP201 Entrepreneurship
5* EI216 Instrumentation System Design Lab
5* EI217 VLSI Lab
5* EI218 Microprocessors and Applications Lab
5* SH203 Essence of Indian Traditional Knowledge
6 EI219 Process Control
6 EI220 Embedded System Design
6 EI221 Robotics and Automation
6 HS202 Industrial Economics and Management
6* EI222 Process Control Lab
6* EI223 Virtual Instrumentation Lab
6* EI224 Embedded System Design Lab
7 EI225 PLC and DCS
7 EI226 Analytical Instruments
7* EI227 Industrial Measurements and Control Lab
7* EI228 Seminar
7* EI229 Mini Project
7* EI230 Professional Ethics
8* EI231 Comprehensive Test
8* EI232 Internship
8* EI233 Project Work
0 EIH01 Measurement data Analysis
0 EIM01 Transducer Engineering
0 EIH02 Design Of Sensors And Transducers
0 EIM02 Measuring Instruments And Testing
0 EIH03 Field Instruments for Process Control
0 EIM03 Measurements In Process Industries
0 EIH04 Advanced control engineering
0 EIM04 Essentials of control engineering
0 EIH05 Cyber Security in Industrial Automation
0 EIM05 Internet of things for automation
0+ EIY01 Signals and Systems
0+ EIY02 Visual Programming for Instrumentation Engineers
0+ EIY03 Industrial Electronics
0+ EIY04 Virtual Instrumentation
0+ EIY05 Digital Signal Processing
0+ EIY06 Applied Soft Computing
0+ EIY07 VLSI Design
0+ EIY08 Biomedical Instrumentation
0+ EIY09 Instrumentation System Design
0+ EIY10 Digital Image Processing
0+ EIY11 Design of Process Control System Components
0+ EIY12 Power Plant Instrumentation
0+ EIY13 Fiber Optics and Laser Instrumentation
0+ EIY14 MEMS
0+ EIY15 Instrumentation in Petrochemical Industry
0+ EIO01 Measurements and Instrumentation
0+ EIO02 Process Instrumentation
0+ EIO03 Principles of Medical Electronics
0+ EIO04 Microcontroller Based System Design
0+ EIO05 Fundamentals of MEMS
"""

private const val N_MECH = """
1 MAUC101 Mathematics I
1 MEUC102 Engineering Mechanics
1 PHUC101 Physics
1 MEUC101 Engineering Graphics
1 HSUA101 English for Communication
1* GEUS101 Basic Engineering Skills Laboratory I
1* GEUV101 NSS, Yoga and Health
1* PHUC102 Physics Laboratory
2 MAUC102 Mathematics II
2 MEUC103 Engineering Thermodynamics
2 CYUC101 Chemistry
2 CSUC101 Programming for Problem Solving
2 HSUA102 Professional English
2* GEUS102 Basic Engineering Skills Laboratory II
2* GEUV102 Essence of Indian Traditional Knowledge
2* CYUC102 Chemistry Laboratory
2* CSUC102 Computer Programming Laboratory
3 MAUC104 Transforms and Partial Differential Equations
3 MEUC104 Fluid Mechanics and Hydraulic Machines
3 MEUC105 Mechanics of Solids
3 MEUC106 Materials Technology
3 MEUC107 Machine Drawing and Drafting
3 HSUA103 Entrepreneurship
3* GEUV103 Environmental Education
3* MEUC108 Fluid Mechanics and Hydraulic Machines Laboratory
3* MEUC109 Material Testing and Metallurgy Laboratory
4 MEUC110 Renewable Energy Sources
4 MEUC111 Thermal Engineering I
4 MEUC112 Kinematics of Machines
4 MEUC113 Manufacturing Processes
4* GEUV104 Universal Human Values
4* MEUC114 Dynamics of Machines Laboratory
4* MEUC115 Manufacturing Processes Laboratory
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 MEUC116 Heat and Mass Transfer
5 MEUC117 Dynamics of Machines
5 MEUC118 Metrology and Measurements
5 MEUC119 Machining Processes
5* MEUC120 Heat Transfer Laboratory
5* MEUC121 Machining Processes Laboratory
6 MEUC122 Thermal Engineering II
6 MEUC123 Design of Machine Elements
6 HSUA105 Industrial Economics and Management
6* MEUC124 Thermal Engineering Laboratory
6* MEUC125 Metrology and Measurements Laboratory
6* MEUC126 Internship
7 MEUC127 Automobile Engineering
7 MEUC128 Computer Integrated Manufacturing
7 MEUC129 Industrial Engineering, Maintenance and Safety
7* MEUC130 Modelling and Simulation Analysis Laboratory
7* MEUC131 Mini Project
7* MEUC132 Comprehensive Viva
8* MEUC133 Project Work
5+ MEUE101 Product Engineering and Design Thinking
5+ MEUE102 Power Plant Engineering
5+ MEUE103 Operations Research
5+ MEUE104 Computer Aided Design
6+ MEUE105 Solar Energy Engineering
6+ MEUE106 Statistical Quality Control
6+ MEUE107 Industrial Robotics
6+ MEUE108 Fluid Power Automation
6+ MEUE109 Finite Element Method
7+ MEUE110 Computational Fluid Dynamics
7+ MEUE111 Total Quality Management
7+ MEUE112 Design of Transmission Systems
7+ MEUE113 Electric and Hybrid Automotive Vehicle Technology
0+ MEUN101 Solar Energy
0+ MEUN102 Wind, Wave and Tidal Energy
0+ MEUN103 Bio-Energy
0+ MEUN104 Hydrogen, OTEC and Geothermal Energy
0+ MEUN105 AI in Mechanical Engineering
0+ MEUN106 Robotics and Automation
0+ MEUN107 Sensors and Actuators
0+ MEUN108 Smart Manufacturing
0+ MEUI101 AI in Manufacturing Engineering
0+ MEUI102 ML Applications in Mechanical Engineering
0+ MEUI103 Fault Diagnosis and Signal Processing
0+ MEUI104 Additive Manufacturing
"""

private const val O_MECH = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 PH201 Physics
1 CY201 Chemistry
1 HS201 English for Communication
1* ME201 Workshop and Manufacturing Practice
1* PH202 Physics Laboratory
1* CY202 Chemistry Laboratory
2 MA202 Mathematics II
2 EE201 Basic Electrical Engineering
2 CS201 Programming for Problem Solving
2 ME202 Engineering Graphics and Computer Aided Drawing
2* CE201 Environmental Science
2* EE202 Electrical Engineering Laboratory
2* CS202 Programming Laboratory
3 MA204 Transforms, PDE and Statistics
3 ME203 Engineering Mechanics
3 ME204 Fluid Mechanics and Hydraulic Machines
3 ME205 Engineering Thermodynamics
3 ME206 Materials Technology
3 ME207 Machine Drawing
3* SH202 Indian Constitution
4 SH201 Biology for Engineers
4 EC234 Elements of Electronics
4 ME208 Mechanics of Solids
4 ME209 Thermal Engineering I
4 ME210 Machining Technology
4 ME211 Kinematics of Machines
4* ME212 Mechanical Engineering Laboratory I
5 ME213 Heat and Mass Transfer
5 ME214 Manufacturing Processes
5 ME215 Dynamics of Machines
5* SH203 Essence of Indian Traditional Knowledge
5* ME216 Mechanical Engineering Laboratory II
6 HS202 Industrial Economics and Management
6 ME217 Thermal Engineering II
6 ME218 Metrology and Measurements
6 ME219 Design of Machine Elements
6* ME220 Seminar
6* ME221 Mechanical Engineering Laboratory III
7 ME222 Operations Research
7 ME223 Industrial Engineering and Management
7 ME224 Advanced Manufacturing Technology
7 EP201 Entrepreneurship
7* ME225 Professional Ethics
8* ME226 Comprehensive Test
8* ME227 Internship
8* ME228 Project Work
0 MEH01 Engineering Optimization
0 MEM01 Heat Power Engineering
0 MEH02 Production Drawing and Cost Estimation
0 MEM02 Manufacturing Technology
0 MEM03 Machine Design
0 MEH04 Product Design and Development
0 MEH05 Surface Engineering
0 MEM05 Process Planning and Cost Analysis
5+ MEY01 Energy and Environmental Engineering
5+ MEY02 Metal Forming Processes
5+ MEY03 Engineering Tribology
5+ MEY04 Automobile Engineering
5+ MEY05 Mechatronics
5+ MEY06 Fluid Power Automation
6+ MEY07 Automotive Fuels, Pollution and Control
6+ MEY08 Maintenance and Safety Engineering
6+ MEY09 Computer Aided Design
7+ MEY10 Cryogenic Engineering
7+ MEY11 Nano Technology and Surface Engineering
7+ MEY12 Design of Transmission Systems
7+ MEY13 Power Plant Engineering
7+ MEY14 Total Quality Management
7+ MEY15 Finite Element Method
0+ MEO01 Renewable Energy
0+ MEO02 Solar Power Engineering
0+ MEO03 Fluid and Thermal Machines
0+ MEO04 Marketing Management
0+ MEO05 Elements of Project Management
0+ MEO06 Introduction to Nanoscience and Nanotechnology
0+ MEO07 Industrial Automation
0+ MEO08 Quantitative Techniques for Engineers
0+ MEO09 Finite Element Analysis
"""

private const val N_MCT = """
1 MAUC101 Mathematics I
1 MTUC101 Basics of Mechatronics
1 PHUC101 Physics
1 MEUC101 Engineering Graphics
1 HSUA101 English for Communication
1* GEUS101 Basic Engineering Skills Laboratory I
1* GEUV101 NSS, Yoga and Health
1* PHUC102 Physics Laboratory
2 MAUC102 Mathematics II
2 MTUC102 Basics of Sensors and Measurements
2 CYUC101 Chemistry
2 CSUC101 Programming for Problem Solving
2 HSUA102 Professional English
2* GEUS102 Basic Engineering Skills Laboratory II
2* GEUV102 Essence of Indian Traditional Knowledge
2* CYUC102 Chemistry Laboratory
2* CSUC102 Computer Programming Laboratory
3 MAUC104 Transforms and Partial Differential Equations
3 MTUC103 Manufacturing Processes
3 MTUC104 Hydraulic and Pneumatic Systems
3 MTUC105 Analog and Digital Electronics
3 HSUA103 Entrepreneurship
3* GEUV103 Environmental Education
3* MTUC107 Hydraulic and Pneumatic Systems Laboratory
3* MTUC108 Analog and Digital Electronics Laboratory
4 MTUC109 Industrial Automation
4 MTUC110 Drone Technology and Design
4 CSUC137 Data Structures and Object Oriented Programming
4 MTUC111 Micro Controller and Embedded System
4* GEUV104 Universal Human Values
4* MTUC112 Industrial Automation Laboratory
4* MTUC113 Micro Controller and Embedded System Laboratory
4* CSUC138 Data Structures and Object Oriented Programming Laboratory
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 MTUC114 Control System
5 MTUC115 Automotive Electronics
5 EEUC131 Electric Motors and Power Electronics in Motion Control
5* MTUC116 Control System Laboratory
5* MTUC117 Automotive Electronics Laboratory
5* MTUC118 Drone Technology and Design Laboratory
6 MTUC119 Computer Integrated Manufacturing
6 MTUC120 Mechatronics System Design
6 MTUC121 Industrial Robotics
6 HSUA105 Industrial Economics Management
6* MTUC122 Computer Integrated Manufacturing Laboratory
6* MTUC123 System Integration Laboratory
6* MTUC124 Industrial Robotics Laboratory
6* MTUC125 Internship
7 MTUC126 Machine Vision
7 MTUC127 Modeling and Simulation
7 MTUC128 Machine Learning in Mechatronics
7* MTUC129 Machine Vision Laboratory
7* MTUC130 Modeling and Simulation Laboratory
7* MTUC131 Mini Project
7* MTUC132 Comprehensive Viva
8* MTUC133 Project Work
0 MTUH101 MEMS & NEMS
0 MTUH102 Autonomous Vehicles & Navigation Systems
0 MTUH103 Nano Electronics & Nano Sensors
0 MTUH104 Deep Learning for Mechatronics Applications
5+ MTUE101 Python Programming
5+ MTUE102 Design Considerations in Manufacturing
5+ MTUE103 Mechatronics and Remote Engineering
5+ MTUE104 Mechatronics in Agriculture
6+ MTUE105 Additive Manufacturing and 3D Printing
6+ MTUE106 Java Programming
6+ MTUE107 Industrial Engineering and Safety
6+ MTUE108 Aerospace Mechatronics
7+ MTUE109 Total Quality Management
7+ MTUE110 VLSI Design
7+ MTUE111 Nanotechnology
7+ MTUE112 Medical Mechatronics
0+ MTUN101 AI in Mechatronics
0+ MTUN102 AI for Robots & Autonomous Systems
0+ MTUN103 AI in Medicine
0+ MTUN104 Applied AI for Manufacturing
0+ MTUN105 Industrial Internet of Things
0+ MTUN106 IoT in Mechatronics
0+ MTUN107 Internet of Robotic Things
0+ MTUN108 Augmented Reality and Virtual Reality
0+ MTUI101 Additive Manufacturing
0+ MTUI102 Intelligent Manufacturing Systems
0+ MTUI103 Digital Manufacturing and IoT
0+ MTUI104 Introduction to Industry 5.0
"""

private const val O_MCT = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 EE201 Basic Electrical Engineering
1 CS201 Programming for Problem Solving
1 ME202 Engineering Graphics and Computer Aided Drawing
1* CE201 Environmental Science
1* EE202 Electrical Engineering Laboratory
1* CS202 Programming Laboratory
2 MA202 Mathematics II
2 PH201 Physics
2 CY201 Chemistry
2 HS201 English for Communication
2* ME201 Workshop and Manufacturing Practice
2* PH202 Physics Laboratory
2* CY202 Chemistry Laboratory
3 MA204 Transforms, PDE and Statistics
3 MT201 Manufacturing Processes
3 MT202 Hydraulic and Pneumatic Systems
3 MT203 Mechanics of Solids and Design
3 EC237 Analog and Digital Electronics
3* MT204 Material Testing & Manufacturing Processes Laboratory
3* MT205 Hydraulic and Pneumatic Systems Laboratory
3* EC238 Analog and Digital Electronics Laboratory
3* SH202 Indian Constitution
4 SH201 Biology for Engineers
4 MT206 Sensors and Measurements
4 CS236 Microprocessor and Micro Controllers
4 EI203 Electronic Design and Fabrication (TCP)
4 CS234 Data Structures and Object Oriented Programming
4* MT207 Sensors and Measurements Laboratory
4* CS237 Microprocessor and Micro Controller Laboratory
4* CS235 Data Structures and Object Oriented Programming Laboratory
4 MT221 Innovative Design Thinking
5 MT208 Control System
5 MT209 Industrial Automation
5 EE235 Power Electronics and Drives
5* SH203 Essence of Indian Traditional Knowledge
5* MT210 Industrial Automation Laboratory
5* MT211 Dynamics and Control Laboratory
5* CS238 Python Programming Laboratory
6 HS202 Industrial Economics and Management
6 MT212 CAD/CAM Technology
6 MT213 Industrial Robotics
6 MT214 Embedded System Design
6* MT222 Engineering Design Project
6* MT215 CAD / CAM/ Robotics Laboratory
6* MT216 Embedded System Design Laboratory
6* CS239 Java Programming Laboratory
7 MT217 Mechatronics System Design
7 MT218 Modeling and Simulation
7* MT219 System Integration Laboratory
7* MT220 Modeling and Simulation Laboratory
7* MT223 Mini Project
7* MT224 Professional Ethics
8* MT225 Comprehensive Test
8* MT226 Internship ( 3 Months Duration)
8* MT227 Project Work
0 MTH01 Engineering Optimization
0 MTM01 Mechatronics
0 MTH02 Advanced Manufacturing Technology
0 MTM02 Sensors and Measurements
0 MTM03 Industrial Automation
0 MTH04 Product Design and Development
0 MTH05 Computer Aided Process Planning
0 MTM05 Mechatronics Design
5+ MTY01 Kinematics and Dynamics of Machines
5+ MTY02 Python Programming
5+ MTY03 Smart Manufacturing
5+ MTY04 Nano Technology
5+ MTY05 Mechatronics and Remote Engineering
5+ MTY06 Design Considerations in Manufacturing
6+ MTY07 Java Programming
6+ MTY08 Machine Vision
6+ MTY09 Maintenance and Safety Engineering
7+ MTY10 Mechatronics in Medicine
7+ MTY11 Artificial Intelligence and Machine Learning
7+ MTY12 Design of Transmission Systems
7+ MTY13 Industry 4.0
7+ MTY14 Automotive Electronics
7+ MTY15 Total Quality Management
0+ MTO01 Mechatronics System Design
0+ MTO02 Industrial Robotics
0+ MTO03 Hydraulic and Pneumatic Systems
0+ MTO04 Industrial Automation
0+ MTO05 Elements of Project Management
0+ MTO06 Introduction to Nanotechnology
0+ MTO07 Automotive Electronics
0+ MTO08 Marketing Management
0+ MTO09 Finite Element Analysis
"""

private const val N_CIVIL = """
1 MAUC101 Mathematics I
1 CEUC101 Applied Mechanics
1 CYUC101 Chemistry
1 CSUC101 Programming for Problem Solving
1 HSUA101 English for Communication
1* GEUS102 Basic Engineering Skills Laboratory II
1* GEUV102 Essence of Indian Traditional Knowledge
1* CYUC102 Chemistry Laboratory
1* CSUC102 Computer Programming Laboratory
2 MAUC102 Mathematics II
2 CEUC102 Building Technology
2 PHUC101 Physics
2 MEUC101 Engineering Graphics
2 HSUA102 Professional English
2* GEUS101 Basic Engineering Skills Laboratory I
2* GEUV101 NSS, Yoga and Health
2* PHUC102 Physics Laboratory
3 CEUC103 Mechanics of Fluids
3 CEUC104 Surveying and Geomatics
3 CEUC105 Mechanics of Solids
3 CEUC106 Concrete Technology
3 HSUA103 Entrepreneurship
3* GEUV104 Universal Human Values
3 CEUC107 Computer-Aided Civil Engineering Drawing
3* CEUC108 Surveying Laboratory
4 CEUC109 Mechanics of Materials
4 MAUC103 Numerical Methods and Statistics
4 CEUC110 Geotechnical Engineering
4 CEUC111 Hydraulics Engineering
4 CEUC112 Environmental Engineering
4* GEUV103 Environmental Education
4* CEUC113 Materials Testing and Evaluation Laboratory I
4* CEUC114 Fluid Mechanics Laboratory
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 CEUC115 Structural Analysis
5 CEUC116 Structural Concrete Design
5 CEUC117 Transportation Engineering
5 HSUA105 Industrial Economics and Management
5* CEUC118 Material Testing and Evaluation Laboratory II
5* CEUC119 Geotechnical Engineering Laboratory
6 CEUC120 Hydrology Water Resources and Irrigation Engineering
6 CEUC121 Estimation Costing and Valuation
6 CEUC122 Design of Steel Structural Elements
6* CEUC123 Environmental Engineering Laboratory
6* CEUC124 Transportation Engineering Laboratory
6* CEUC125 Internship
7 CEUC126 Foundation Engineering
7 CEUC127 Construction Management
7 CEUC128 Industrial Waste Disposal and Treatment
7 CEUC129 Computer Aided Analysis, Design and Detailing of RC Elements
7* CEUC130 Mini Project
7* CEUC131 Comprehensive Viva
8* CEUC132 Project Work
0 CEUH101 Advanced Surveying
0 CEUH103 Coastal and Offshore Structures
0 CEUH104 Highway and Airport Pavement Design
5+ CEUE101 Disaster Management
5+ CEUE102 Design of Prestressed Concrete Structures
5+ CEUE103 Construction Equipment and Resource Planning
5+ CEUE104 Environmental Geotechnology
5+ CEUE105 Formwork for Concrete Structures
6+ CEUE106 Safety Practices in Construction
6+ CEUE107 Advanced Structural Analysis
6+ CEUE108 Geotechnical Processes and Application
6+ CEUE109 Irrigation Engineering
6+ CEUE110 Advanced Reinforced Concrete Structures
7+ CEUE111 Bridge Engineering
7+ CEUE112 Earthquake Resistant Structures
7+ CEUE113 Railways, Airport and Harbour Engineering
7+ CEUE114 Design and Construction of Prefabricated Structures
7+ CEUE115 Advanced Steel Design
0+ CEUN101 Ecofriendly Building Materials for Construction
0+ CEUN102 Disaster Management
0+ CEUN103 Air, Water and Noise Pollution
0+ CEUN104 Environmental Health and Safety
0+ CEUI101 Robotics and Automation
0+ CEUI103 Non-Destructive Testing
0+ CEUI104 3D Printing and Advanced Material Science
"""

private const val O_CIVIL = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 EE201 Basic Electrical Engineering
1 CS201 Programming for Problem Solving
1 ME202 Engineering Graphics and Computer Aided Drawing
1* CE201 Environmental Science
1* EE202 Basic Electrical Engineering Laboratory
1* CS202 Programming Laboratory
2 MA202 Mathematics II
2 PH201 Physics
2 CY201 Chemistry
2 HS201 English for Communication
2* ME201 Workshop and Manufacturing Practice
2* PH202 Physics Laboratory
2* CY202 Chemistry Laboratory
3 SH201 Biology for Engineers
3 CE202 Engineering Mechanics
3 CE203 Engineering Geology
3 CE204 Fluid Mechanics
3 CE205 Building Technology
3 CE206 Surveying and Geomatics
3 CE207 Computer-Aided Civil Engineering Drawing
3* CE208 Surveying Laboratory
4 MA203 Numerical Methods and Statistics
4 CE209 Disaster Management
4 CE210 Hydraulics Engineering
4 EI212 Instrumentation and Sensor Technologies for Civil Engg
4 CE211 Concrete Technology
4 CE212 Basics of Solid Mechanics
4* CE213 Materials Testing and Evaluation Laboratory I
4* CE214 Fluid Mechanics Laboratory
4* SH202 Indian Constitution
5 CE215 Mechanics of Materials
5 CE216 Environmental Engineering
5 CE217 Transportation Engineering
5 CE218 Hydrology Water Resources and Irrigation Engineering
5* CE219 Highway and Concrete Laboratory
5* CE220 Environmental Engineering Laboratory
5 EP201 Entrepreneurship
6 CE221 Structural Analysis
6 CE222 Structural Concrete Design
6 CE223 Geotechnical Engineering
6 CE224 Estimation Costing and Valuation
6* CE225 Geotechnical Engg. Laboratory
6* CE226 Structural Mechanics Laboratory
6* SH203 Essence of Indian Traditional Knowledge
7 HS202 Industrial Economics & Management
7 CE227 Computer Aided Analysis and Design of Structures
7* CE228 Seminar
7* CE229 Professional Practice, Law & Ethics
8* CE230 Comprehensive Test
8* CE231 Internship
8* CE232 Project Work
0 CEH01 Eco-friendly Building Materials and Construction
0 CEM01 Materials and Technologies of Building
0 CEH02 Coastal and Off Shore Structures
0 CEM02 Basics in Surveying
0 CEH03 Design of Pre-stressed Concrete Structures
0 CEM03 Mechanics of Solids and Fluids
0 CEH04 Environmental Impact Assessment and Audit
0 CEM04 Pavement Materials and Ground Improvement
0 CEH05 Design of Steel Structural Elements
0 CEM05 Basics of Structural Design
0+ CEO01 Non Destructive Testing
0+ CEO02 Building Lighting and Ventilation Engineering
0+ CEO03 Air, Water and Noise Pollution
0+ CEO04 Airport and Harbour Engineering
0+ CEO05 Fluid Mechanics and Strength of Materials
5+ CEY01 Failure Assessment and Rehabilitation of Structures
5+ CEY02 Safety Practices in Construction
5+ CEY03 Construction Methods and Equipments Planning
6+ CEY04 Construction Management
6+ CEY05 Utilization of Waste Materials in Construction
6+ CEY06 Airport Harbour and Tunnel Engineering
7+ CEY07 Finite Element Analysis
7+ CEY08 Advanced Structural Analysis
7+ CEY09 Advanced Reinforced Concrete Structures
7+ CEY10 Advanced Steel Design
7+ CEY11 Earthquake Resistant Structures
7+ CEY12 Bridge Engineering
7+ CEY13 Geotechnical Processes and Application
7+ CEY14 Highway and Airport Pavement Design
7+ CEY15 Industrial Waste Disposal and Treatment
7+ CEY16 Foundation Engineering
7+ CEY17 Design and Construction of Prefabricated Structures
7+ CEY18 Environmental Geo-technology
7+ CEY19 Formwork for Concrete Structures
"""

private const val N_CHEM = """
1 MAUC101 Mathematics I
1 CHUC101 Basics of Chemical Engineering
1 PHUC101 Physics
1 MEUC101 Engineering Graphics
1 HSUA101 English for Communication
1* GEUS101 Basic Engineering Skills Laboratory I
1* GEUV101 NSS, Yoga and Health
1* PHUC102 Physics Laboratory
2 MAUC102 Mathematics II
2 CHUC102 Process Calculations
2 CYUC101 Chemistry
2 CSUC101 Programming for Problem Solving
2 HSUA102 Professional English
2* GEUS102 Basic Engineering Skills Laboratory II
2* GEUV102 Essence of Indian Traditional Knowledge
2* CYUC102 Chemistry Laboratory
2* CSUC102 Computer Programming Laboratory
3 MAUC103 Transforms and Partial Differential Equations
3 CHUC103 Chemical Engineering Thermodynamics
3 CHUC104 Chemical Engineering Fluid Mechanics
3 CHUC105 Process Heat Transfer
3 CHUC106 Mechanical Operations
3 HSUA103 Entrepreneurship
3* GEUV103 Environmental Education
3* CHUC107 Fluid Mechanics and Mechanical Operations Lab
3* CHUC108 Process Heat Transfer Lab
4 CHUC109 Basics of Mass Transfer
4 CHUC110 Chemical Reaction Engineering I
4 CHUC111 Chemical Process Industry
4 CHUC112 Chemical Engineering Practice
4* GEUV104 Universal Human Values
4* CHUC113 Mass Transfer Operations Lab
4* CHUC114 Chemical Engineering Plant Simulation Lab
4 HSUA104 Foreign Language
4 HSUA106 Design Thinking
5 CHUC115 Mass Transfer Operations
5 CHUC116 Chemical Reaction Engineering II
5 CHUC117 Process Equipment and Design
5 HSUA105 Industrial Economics and Management
5* CHUC118 Chemical Engineering Equipment Design of Lab
5* CHUC119 Chemical Reaction Engineering Lab
6 CHUC120 Computational Methods for Chemical Engineers
6 CHUC121 Process Dynamics and Control
6 CHUC122 Pollution Control in Process Industries
6* CHUC123 Chemical Engineering Computational Lab
6* CHUC124 Process Dynamics and Control Lab
6* CHUC125 Internship
7 CHUC126 Transport Phenomena
7 CHUC127 Process Engineering & Economics
7 CHUC128 Risk and Safety Management in Process Industries
7* CHUC129 Mini Project
7* CHUC130 Comprehensive Viva
8* CHUC131 Project Work
0+ CHUE101 Energy Engineering
0+ CHUE102 Nuclear Technology
0+ CHUE103 Polymer Science and Technology
0+ CHUE104 Petroleum Refinery Engineering
0+ CHUE105 Petrochemical Technology
0+ CHUE106 Fluidisation Engineering
0+ CHUE107 Semiconductor Processing
0+ CHUE108 Dairy Process Technology
0+ CHUE109 Chemical Process Optimisation
0+ CHUE110 Bioprocess Engineering
0+ CHUN101 Renewable Energy
0+ CHUN102 Conventional Energy
0+ CHUN103 Energy Conservation and Management in Process Industries
0+ CHUN104 Green and Sustainable Energy Engineering
0+ CHUN105 Air Pollution Control
0+ CHUN106 Waste Water Engineering
0+ CHUN107 Solid Waste Management
0+ CHUN108 Unit Operations and Process in Environmental Engineering
0+ CHUI101 Basics of New Separation Techniques
0+ CHUI102 Membrane Separation Technology
0+ CHUI103 Process Integration
0+ CHUI104 Process Modelling and Simulation
"""

private const val O_CHEM = """
1* FY201 Induction Programme
1 MA201 Mathematics I
1 PH201 Physics
1 CY201 Chemistry
1 HS201 English for Communication
1* ME201 Workshop and Manufacturing Practice
1* PH202 Physics Laboratory
1* CY202 Chemistry Laboratory
2 MA202 Mathematics II
2 EE201 Basic Electrical Engineering
2 CS201 Programming for Problem Solving
2 ME202 Engineering Graphics and Computer Aided Drawing
2* CE201 Environmental Science
2* EE202 Basic Electrical Engineering Laboratory
2* CS202 Programming Laboratory
3 CY203 Chemistry for Chemical Engineering
3 CE233 Engineering Mechanics and Mechanics of Solids
3 CH201 Momentum Transfer
3 CH202 Process Calculations
3 SH201 Biology for Engineers
3* CY204 Chemistry Lab for Chemical Engineering
3* SH202 Indian Constitution
4 MA204 Transforms, Partial Differential Equations and Statistics
4 CH203 Process Heat Transfer
4 CH204 Mechanical Operations
4 CH205 Chemical Engineering Thermodynamics
4 CH206 Mass Transfer I
4 EC234 Elements of Electronics
4* CH207 Chemical Engineering Lab I
5 CH208 Mass Transfer II
5 CH209 Chemical Reaction Engineering I
5 CH210 Chemical Process Industries
5* CH211 Chemical Engineering Lab II
5 EP201 Entrepreneurship
6 CH212 Chemical Reaction Engineering II
6 CH213 Computational Methods and Practice in Chemical Engineering
6 HS202 Industrial Economics and Management
6* CH214 Chemical Engineering Lab III
6* SH203 Essence of Indian Traditional Knowledge
7 CH215 Transport Phenomena
7 CH216 Process Dynamics & Control
7 CH217 Process Equipment Design & Practice
7 CH218 Process Engineering Economics
7* CH219 Chemical Engineering Lab - IV
7* CH220 Seminar
7* CH221 Professional Ethics
8* CH222 Comprehensive Test
8* CH223 Internship
8* CH224 Project Work
0 CHM02 Fluid Flow and Particle Technology
0 CHM03 Heat Transfer and Thermodynamics
5+ CHY01 Polymer Science and Technology
5+ CHY02 New Separation Techniques
5+ CHY03 Semiconductor Processing Technology
5+ CHY04 Petrochemical Technology
5+ CHY05 Energy Technology and Management
6+ CHY06 Petroleum Refinery Engineering
6+ CHY07 Nuclear Technology
6+ CHY08 Membrane Technology
6+ CHY09 Chemical Engineering Practice
6+ CHY10 Fluidization Engineering
7+ CHY11 Risk and Safety Management in Process Industries
7+ CHY12 Pollution Control in Process Industries
7+ CHY13 Bio Process Engineering
7+ CHY14 Process Optimization
0+ CHO01 Principles of Process Engineering
0+ CHO02 Green Chemistry and Engineering
0+ CHO03 Energy Engineering
0+ CHO04 Introduction to Semiconductor Processing
"""

private const val P_MCA = """
1 MA353 Mathematics for Computer Science
1 CA301 Data Structures and Algorithms
1 CA302 Object Oriented Programming
1 CA303 Computer Organization and Architecture
1 CA304 Software Engineering
1* CA305 Data Structures and Algorithms Laboratory
1* CA306 Object Oriented Programming Laboratory
2 CA307 Database Management Systems
2 CA308 Computer Networks
2 CA309 Operating Systems
2* HS303 Communication Skills
2* CA310 Database Management Systems Laboratory
2* CA311 Operating Systems and Computer Networks Laboratory
3 CA312 Full Stack Development
3 CA313 Mobile Application Development
3* CA314 Full Stack Development Laboratory
3* CA315 Mobile Application Development Laboratory
3* CA316 Mini Project
4* CA317 Comprehensive Viva Voce
4* CA318 Project Work & Dissertation
"""

private const val P_MCAO = """
1 MA253 Mathematics for Computer Science
1 CA201 Data Structures and Algorithms
1 CA202 Object Oriented Programming
1 CA203 Computer Organization and Architecture
1 CA204 Software Engineering
1* CA205 Data Structures and Algorithms Laboratory
1* CA206 Object Oriented Programming Laboratory
2 CA207 Database Management Systems
2 CA208 Computer Networks
2 CA209 Operating Systems
2 HS251 Communication Skills
2* CA210 Database Management Systems Laboratory
2* CA211 Operating Systems and Computer Networks Laboratory
3 CA212 Internet and Web Programming
3 CA213 Mobile Application Development
3* CA214 Web Programming Laboratory
3* CA215 Mobile Application Development Laboratory
3* CA216 Mini Project
4* CA217 Comprehensive Viva Voce
4* CA218 Project Work & Dissertation
"""

private const val P_MSC = """
1 PH351 Mathematical Methods for Physics
1 PH352 Classical and Statistical Mechanics
1 PH353 Material Science I
1 CE378 Strength of Materials Theory
1* CE379 Strength of Materials Laboratory
1* IR351 Instrumentation Laboratory
2 PH354 Material Science II
2 PH355 Quantum Mechanics
2 CS396 Computer Programming in C++
2* PH356 Material Science Laboratory I
2* CS397 Computer Programming Laboratory
3 PH357 Nuclear and Particle Physics
3 PH358 Smart Materials
3 PH359 Electromagnetic Theory
3* PH360 Material Science Laboratory II
3* ME396 Workshop Practice
3* PH361 Project - Phase I
4* PH362 Project - Phase II
"""

private const val P_MSCO = """
1 PH251 Mathematical Methods for Physics
1 PH252 Classical and Statistical Mechanics
1 PH253 Materials Science I
1 CE278 Strength of Materials
1* CE279 Strength of Materials Laboratory
1* EI296 Instrumentation Laboratory
2 PH254 Materials Science II
2 PH255 Quantum Mechanics
2 CS296 Computer Programming in C
2* PH256 Materials Science Laboratory I
2* CS297 Computer Programming Laboratory
3 PH257 Nuclear and Particle Physics
3 PH258 Smart Materials
3 PH259 Electromagnetic Theory
3* PH260 Materials Science Laboratory II
3* ME296 Workshop Practice
3* PH261 Project Phase-I - Seminar
4* PH262 Project Phase II
"""

private const val P_MBA = """
1 MB251 Basic Course on Entrepreneurship
1 MB252 Design Thinking
1* MB253 Design Thinking Lab
1 MB254 Digital Tools for Entrepreneurship
1 MB255 New Product Development & Project Management
1 MB256 Entrepreneurial Finance and Business Accounting
1* MB257 Development of Business Model Submission Project
1 MB258 Business Accounting Tools
2 MB259 Marketing and Sales Management
2 MB260 POC and Development of Business Plan
2 MB261 Marketing Tools
2* MB262 Incubation Center Residential Program
3 MB263 Legal & Compliance for Startups
3* MB264 Legal Contracts and Patent Filing Compliance Lab
3 MB265 HR Management and Organizational Behavior
3* MB266 E-Commerce Lab
4* MB267 Venture Creation Program
4 MB268 Strategic Management
1 MB269 Principles of International Management
1 MB270 Business Regulatory Framework
1 MB271 Managerial Economics
1 MB272 Accounts for Managers
1 MB273 Global Business Environment
1 MB274 Managerial Communication
1 MB275 Digital Techniques for Global Managers
2 MB276 Global Marketing Management
2 MB277 International Financial Management
2 MB278 International Human Resource Management
2 MB279 International Trade Logistics & Shipping
2 MB280 International Trade Laws
2 MB281 Business Research Methods
2* MB282 Summer Internship
3 MB283 International Business Strategy
3 MB284 FOREX Management
3 MB285 Tax Planning & Management for International Business
3 MB286 Risk Management in International Business
3* MB287 Port Visit
4 MB288 Corporate Governance and Business Ethics
4 MB289 International Economics
4* MB290 Project Work
4* MB291 Comprehensive VIVA Voce
"""

// Collected from copies on the web, not from PTU's own pages: the subjects of six of the M.Tech courses.
private const val P_MTECH = """
1+ CS251 Probability and Statistics for Data Science
1+ CS252 Data Science Essentials
1+ CS253 Machine Learning
1* CS254 Machine Learning Laboratory
1+ CS255 Research Methodology and IPR
2+ CS256 Next Generation Databases
2+ CS257 Big Data Mining and Analytics
2+ CS258 Deep Learning
2* CS259 Data Analytics and Deep Learning Laboratory
2* CS260 Mini Project Work and Seminar
3* CS261 Dissertation - Phase I
4* CS262 Dissertation - Phase II
0+ CSZ01 Advanced Data Structures and Algorithms
0+ CSZ02 Computing Systems for Data Science
0+ CSZ03 Artificial Intelligence and Intelligent Systems
0+ CSZ04 Python for Data Science
0+ CSZ05 Data Warehouse and Data Mining
0+ CSZ08 Statistical Modeling with R
0+ CSZ11 Data Visualization
0+ CSZ12 Data Security and Access Control
1+ CS263 Mathematical Foundations of Information Security
1+ CS264 Advanced Data Structures and Algorithms
1+ CS265 Principles of Information Security
1* CS266 Information Security Laboratory - I
2+ CS267 Network Security Essentials
2+ CS268 Information Security Standards and Policies
2+ CS269 Ethical Hacking
2* CS270 Information Security Laboratory - II
2* CS271 Mini Project and Seminar
3* CS272 Dissertation - Phase I
4* CS273 Dissertation - Phase II
0+ CSZ26 Security in IoT
1+ EE251 Analysis of Power Converters
1+ EE252 Modern Control Theory
1+ EE253 Solid State Controlled Electrical Drives
1* EE254 Solid State Systems Laboratory
1+ EE255 Research Methodology and IPR
2+ EE256 Digital Control Systems
2+ EE257 Special Electrical Machines and Drives
2+ EE258 Vector Controlled AC Drives
2* EE259 Electrical Drives Laboratory
2* EE260 Mini Project and Seminar
3* EE261 Dissertation - Phase I
4* EE262 Dissertation - Phase II
1+ MA251 Probability and Stochastic Process
1+ EC251 Advanced Digital Communication
1+ EC252 Advanced Digital Signal Processing
1* EC262 Advanced Signal Processing and Communication Laboratory
1+ EC254 Research Methodology and IPR
2+ EC263 Wireless Communication Systems
2+ EC256 Advanced Radiating Systems
2+ EC264 CDMA and OFDM for Multiuser Communication
2* EC265 Wireless Communication Laboratory
2* EC266 Mini Project
1+ ME251 Thermodynamic Analysis of Energy Systems
1+ ME252 Analysis of Heat and Mass Transfer
1+ ME253 Design of Thermal Equipment
1* ME254 Energy Engineering Laboratory
0+ ME255 Research Methodology and IPR
2+ ME256 Computational Fluid Dynamics
2+ ME257 Modelling and Simulation of Energy Systems
2+ ME258 Optimization Techniques
2* ME259 Computational Techniques Laboratory
2* ME260 Mini Project and Seminar
3* ME261 Dissertation - Phase I
4* ME262 Dissertation - Phase II
1+ CE251 Advanced Structural Analysis
1+ CE252 Advanced Solid Mechanics
1* CE253 Structural Design Lab
0+ CE255 Research Methodology and IPR
0+ OE201 Business Analytics
0+ OE203 Operations Research
"""
