//! Which cores the networks run on.

/// What the rule says.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Choice {
    Faster(Vec<usize>),
    Keep(Reason),
}

/// Why nothing is changed.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Reason {
    AllowedUnread,
    FrequencyUnread(usize),
    AllEqual,
    FewerThanTwoFaster,
}

/// The faster cores are those above the lowest frequency of the allowed ones. Nothing is changed
/// when the allowed cores or one of their frequencies cannot be read, when all are equal, or when
/// fewer than two are faster.
pub fn choose(allowed: Option<&[usize]>, frequency: impl Fn(usize) -> Option<u64>) -> Choice {
    let Some(allowed) = allowed.filter(|cpus| !cpus.is_empty()) else {
        return Choice::Keep(Reason::AllowedUnread);
    };
    let mut speeds = Vec::with_capacity(allowed.len());
    for &cpu in allowed {
        let Some(speed) = frequency(cpu) else {
            return Choice::Keep(Reason::FrequencyUnread(cpu));
        };
        speeds.push((cpu, speed));
    }
    let slowest = speeds.iter().map(|&(_, speed)| speed).min();
    let faster: Vec<usize> = speeds
        .iter()
        .filter(|&&(_, speed)| Some(speed) > slowest)
        .map(|&(cpu, _)| cpu)
        .collect();
    match faster.len() {
        0 => Choice::Keep(Reason::AllEqual),
        1 => Choice::Keep(Reason::FewerThanTwoFaster),
        _ => Choice::Faster(faster),
    }
}

/// The content of a `cpuinfo_max_freq` file, in kHz.
pub fn parse_frequency(text: &str) -> Option<u64> {
    text.trim().parse().ok()
}
