package cn.veryai.arcreactor.actor.instance.model;

import java.io.Serializable;

/** Local flavor and hardware details captured at creation. VRAM is total GPU memory in GB. */
public record InstanceFlavor(String flavorId, String cpuName, String gpuName, int vram, String gpuTypeId) implements Serializable {}
