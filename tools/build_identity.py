"""Validate the Build identity shared by CI and release metadata."""
import re
from datetime import date

BUILD_PATTERN = re.compile(r"([0-9]{8})-([0-9]{1,8})")


def build_key(value):
    match = BUILD_PATTERN.fullmatch(value)
    if match is None:
        raise ValueError("Invalid Build")
    day, sequence = date.fromisoformat(match[1]), int(match[2])
    if str(sequence) != match[2]:
        raise ValueError("Noncanonical Build")
    return day, sequence


def require_build_advance(previous, current):
    old_day, old_sequence = build_key(previous)
    day, sequence = build_key(current)
    # The app orders Builds by date and sequence; the delivery sequence is
    # also globally increasing (including across the date boundary).
    if day < old_day or sequence <= old_sequence:
        raise ValueError("Build date must not decrease and sequence must increase")


def main():
    import argparse

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("current")
    parser.add_argument("previous", nargs="?")
    args = parser.parse_args()
    try:
        if args.previous is None:
            build_key(args.current)
        else:
            require_build_advance(args.previous, args.current)
    except ValueError as exc:
        parser.error(str(exc))


if __name__ == "__main__":
    main()
