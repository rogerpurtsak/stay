import { Modal, Text, TouchableOpacity, Pressable } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

export type ActionSheetItem = {
  key: string;
  label: string;
  icon: keyof typeof Ionicons.glyphMap;
  destructive?: boolean;
  onPress: () => void;
};

/** A plain bottom sheet with a few actions and Cancel. Tapping outside closes it. */
export function ActionSheet({ visible, title, items, onClose }: {
  visible: boolean;
  title?: string;
  items: ActionSheetItem[];
  onClose: () => void;
}) {
  return (
    <Modal visible={visible} transparent animationType="fade" onRequestClose={onClose}>
      <Pressable onPress={onClose} style={{ flex: 1, backgroundColor: 'rgba(0,0,0,0.35)', justifyContent: 'flex-end' }}>
        <Pressable onPress={() => {}} className="bg-white rounded-t-3xl px-6 pt-5 pb-10">
          {title ? <Text className="text-xs text-gray-400 uppercase tracking-widest mb-2">{title}</Text> : null}
          {items.map(item => (
            <TouchableOpacity
              key={item.key}
              // iOS cannot present another modal or alert while this one is still animating out
              onPress={() => { onClose(); setTimeout(item.onPress, 350); }}
              className="flex-row items-center gap-3 py-4 border-b border-gray-100"
            >
              <Ionicons name={item.icon} size={20} color={item.destructive ? '#EF4444' : '#111827'} />
              <Text className={`text-base font-medium ${item.destructive ? 'text-red-500' : ''}`}>{item.label}</Text>
            </TouchableOpacity>
          ))}
          <TouchableOpacity onPress={onClose} className="py-4 items-center">
            <Text className="text-gray-400 text-base">Cancel</Text>
          </TouchableOpacity>
        </Pressable>
      </Pressable>
    </Modal>
  );
}
