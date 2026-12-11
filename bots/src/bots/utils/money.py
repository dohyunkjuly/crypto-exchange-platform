from decimal import Decimal, localcontext

__all__ = ["D", "floor_to", "ceil_to", "round_to", "fmt", "scale_of"]

D = Decimal


def floor_to(value: Decimal, step: Decimal) -> Decimal:
    if step <= 0:
        raise ValueError(f"step must be positive, got {step}")
    remainder = value % step
    return value - (remainder + step if remainder < 0 else remainder)


def ceil_to(value: Decimal, step: Decimal) -> Decimal:
    if step <= 0:
        raise ValueError(f"step must be positive, got {step}")
    remainder = value % step
    if remainder > 0:
        return value + (step - remainder)
    return value - remainder


def round_to(value: Decimal, step: Decimal, *, up: bool) -> Decimal:
    return ceil_to(value, step) if up else floor_to(value, step)


def fmt(value: Decimal) -> str:
    with localcontext() as ctx:
        ctx.prec = 40
        normalised = value.normalize()
        if normalised == normalised.to_integral_value():
            normalised = normalised.quantize(Decimal(1))
        return format(normalised, "f")


def scale_of(step: Decimal) -> int:
    exponent = step.normalize().as_tuple().exponent
    return max(0, -int(exponent))
