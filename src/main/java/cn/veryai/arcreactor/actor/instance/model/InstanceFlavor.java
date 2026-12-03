package cn.veryai.arcreactor.actor.instance.model;

import java.io.Serializable;

/** Local flavor ID and hardware names captured at creation. */
public record InstanceFlavor(String flavorId, String cpuName, String gpuName) implements Serializable {}
