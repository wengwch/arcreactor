#cloud-config


write_files:
  - path: /etc/ceph/ceph.client.manila.secret
    permissions: '0600'
    content: |
      ${share_access_key}

  - path: /usr/local/bin/configure-vlan.sh
    owner: root:root
    permissions: '0700'
    content: |
      #!/bin/bash
      set -e

      IFACE=$(ip -4 route show default | awk 'NR==1 {print $5}')

      if [ -z "$IFACE" ]; then
      echo "ERROR: Default network interface not found"
      exit 1
      fi

      VLAN_ID="${segmentId}"
      VLAN_IFACE="$IFACE.$VLAN_ID"
      VLAN_MAC="${macaddress}"
      VLAN_IP="${ipv4}"
      CON_NAME="vlan-$VLAN_ID"

      echo "Configuring VLAN: $VLAN_IFACE"

      systemctl enable --now NetworkManager

      if nmcli -g GENERAL.STATE connection show "$CON_NAME" >/dev/null 2>&1 || nmcli connection show "$CON_NAME" >/dev/null 2>&1; then
      nmcli connection delete "$CON_NAME"
      fi

      nmcli connection add \
      type vlan \
      con-name "$CON_NAME" \
      ifname "$VLAN_IFACE" \
      dev "$IFACE" \
      id "$VLAN_ID" \
      ipv4.method manual \
      ipv4.addresses "$VLAN_IP" \
      ipv4.never-default yes \
      ipv6.method disabled \
      connection.autoconnect yes

      nmcli connection modify "$CON_NAME" \
      802-3-ethernet.cloned-mac-address "$VLAN_MAC"

      <#if hostRoutes?has_content>
          <#list hostRoutes as key, value>
              nmcli connection modify "$CON_NAME" \
              +ipv4.routes "${key} ${value}"
          </#list>
      </#if>

      nmcli connection up "$CON_NAME"
      echo "VLAN configuration completed"

  - path: /etc/systemd/system/jupyterlab.service
    owner: root:root
    permissions: '0644'
    content: |
      [Unit]
      Description=JupyterLab Service
      Wants=network-online.target
      After=network-online.target remote-fs.target

      [Service]
      Type=simple
      User=kylin
      WorkingDirectory=/home/kylin/work
      ExecStart=/home/kylin/work/.venv/bin/jupyter-lab   --ServerApp.ip=0.0.0.0   --ServerApp.open_browser=False   --ServerApp.token='${jupyter_token}'   --ServerApp.root_dir=/home/kylin/work/
      Restart=always
      RestartSec=10

      [Install]
      WantedBy=multi-user.target

runcmd:
  - echo '${username}:${password}' | chpasswd
  - mkdir -p /home/kylin/work/share_data
  - /bin/bash /usr/local/bin/configure-vlan.sh
  - |
    grep -Fq ' /home/kylin/work/share_data ceph ' /etc/fstab || \
    echo '${share_export_location} /home/kylin/work/share_data ceph name=${share_access_to},secretfile=/etc/ceph/ceph.client.manila.secret,mds_namespace=${manila_fs_name},noatime,_netdev 0 0' >> /etc/fstab
  - mount /home/kylin/work/share_data
  - chown kylin:kylin /home/kylin/work
  - systemctl daemon-reload
  - systemctl stop firewalld
  - systemctl enable jupyterlab
  - systemctl start jupyterlab
