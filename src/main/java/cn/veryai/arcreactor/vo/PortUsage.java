package cn.veryai.arcreactor.vo;

/** Port numbers are the bit indices in the Base64-encoded HTTP response. */
public record PortUsage(int total, int used, int available, byte[] portMask) {
    public PortUsage {
        portMask = portMask.clone();
    }

    @Override public byte[] portMask() { return portMask.clone(); }
}
