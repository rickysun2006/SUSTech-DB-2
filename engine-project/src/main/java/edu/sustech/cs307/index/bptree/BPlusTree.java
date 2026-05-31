package edu.sustech.cs307.index.bptree;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;

/**
 * 通用 B+ 树（B+ Tree）有序索引数据结构。
 * 
 * B+ 树是数据库索引的经典实现，本引擎在 BPlusTreeIndex 中
 * 以 BPlusTree<ValueComparable, RID> 的形式使用它，将索引列值映射到堆表记录地址。
 * 
 *
 * <h3>B+ 树结构（答辩要点）</h3>
 * 
 *                    [ InternalNode: 分隔键 keys + 子指针 children ]
 *                   /          |          \
 *     [ LeafNode: k1→v1, k2→v2 ] ↔ [ LeafNode: k3→v3, ... ] ↔ ...   ← 叶子链表
 * 
 * 
 *   内部节点（InternalNode）：仅存储路由键和子节点指针，不存数据值；
 *       键用于二分查找定位应下沉的子树。
 *   叶子节点（LeafNode）：存储 (key, value) 对，键有序排列；
 *       叶子间通过 next 指针形成链表，支持高效范围扫描。
 *   分支因子（branchingFactor）：默认 128，控制节点容量。
 *       内部节点最多 branchingFactor 个子指针；叶子最多 branchingFactor-1 个键值对。
 * 
 *
 * <h3>核心操作复杂度</h3>
 * 
 *   查找 search：O(log n)，从根到叶子的二分下沉
 *   插入 insert：O(log n)，可能触发叶子/内部节点 split 及根分裂
 *   删除 delete：O(log n)，可能触发 underflow 后的 merge 与根收缩
 *   范围查询 searchRange：O(log n + k)，定位起始叶子后沿链表顺序收集 k 个结果
 * 
 *
 * <h3>分裂与合并策略</h3>
 * 
 *   叶子 split：后半段键值对移入新兄弟叶子，更新 next 链表指针
 *   内部 split：中间键上推至父节点，后半段子树移入新兄弟
 *   underflow merge：与左/右兄弟合并，必要时从父节点删除分隔键
 * 
 *
 * @param <K> 键类型，须实现 Comparable（本引擎中为 ValueComparable）
 * @param <V> 值类型（本引擎中为 RID） * 相关：BPlusTreeIndex（索引适配层）
 */
public class BPlusTree<K extends Comparable<? super K>, V> {

	/**
	 * 范围查询的边界策略：开区间（EXCLUSIVE）或闭区间（INCLUSIVE）。
	 * 用于 #searchRange 精确控制 (key1, key2) 的左右端点是否包含。
	 */
	public static enum RangePolicy {
		/** 不包含边界值：key > key1 AND key < key2 */
		EXCLUSIVE,
		/** 包含边界值：key >= key1 AND key <= key2 */
		INCLUSIVE
	}

	/** 未指定分支因子时使用的默认值（128）。 */
	private static final int DEFAULT_BRANCHING_FACTOR = 128;

	/**
	 * 分支因子：衡量内部节点的子指针数量上限，以及叶子节点的键值对数量上限。
	 * 较大的分支因子减少树高，但增加节点内二分查找和分裂/合并的开销。
	 */
	private int branchingFactor;

	/** B+ 树的根节点；初始为空的 LeafNode，分裂后可能升级为 InternalNode。 */
	private Node root;

	/** 使用默认分支因子 128 创建空 B+ 树（初始根为叶子节点）。 */
	public BPlusTree() {
		this(DEFAULT_BRANCHING_FACTOR);
	}

	/**
	 * 指定分支因子创建空 B+ 树。
	 *
	 * @param branchingFactor 分支因子，必须 &gt; 2
	 */
	public BPlusTree(int branchingFactor) {
		if (branchingFactor <= 2)
			throw new IllegalArgumentException("Illegal branching factor: "
					+ branchingFactor);
		this.branchingFactor = branchingFactor;
		root = new LeafNode();
	}

	/**
	 * Returns the value to which the specified key is associated, or
	 * null if this tree contains no association for the key.
	 *
	 * 
	 * A return value of null does not necessarily indicate that
	 * the tree contains no association for the key; it's also possible that the
	 * tree explicitly associates the key to null.
	 * 
	 * @param key
	 *            the key whose associated value is to be returned
	 * 
	 * @return the value to which the specified key is associated, or
	 *         null if this tree contains no association for the key
	 */
	public V search(K key) {
		return root.getValue(key);
	}

	/**
	 * Returns the values associated with the keys specified by the range:
	 * key1 and key2.
	 * 
	 * @param key1
	 *            the start key of the range
	 * @param policy1
	 *            the range policy, RangePolicy#EXCLUSIVE or
	 *            RangePolicy#INCLUSIVE
	 * @param key2
	 *            the end end of the range
	 * @param policy2
	 *            the range policy, RangePolicy#EXCLUSIVE or
	 *            RangePolicy#INCLUSIVE
	 * @return the values associated with the keys specified by the range:
	 *         key1 and key2
	 */
	public List<V> searchRange(K key1, RangePolicy policy1, K key2,
			RangePolicy policy2) {
		return root.getRange(key1, policy1, key2, policy2);
	}

	/**
	 * 范围查询，返回 (key, value) 对列表，供索引层构造 Entry 迭代器。
	 */
	public List<Map.Entry<K, V>> searchRangeEntries(K key1, RangePolicy policy1, K key2,
			RangePolicy policy2) {
		if (root.keyNumber() == 0) {
			return Collections.emptyList();
		}
		return root.getRangeEntries(key1, policy1, key2, policy2);
	}

	/** 返回树中最小的键；空树返回 null。 */
	public K getMinKey() {
		if (root.keyNumber() == 0) {
			return null;
		}
		Node node = root;
		while (node instanceof InternalNode internal) {
			node = internal.children.get(0);
		}
		LeafNode leaf = (LeafNode) node;
		return leaf.keys.get(0);
	}

	/** 返回树中最大的键；空树返回 null。 */
	public K getMaxKey() {
		if (root.keyNumber() == 0) {
			return null;
		}
		Node node = root;
		while (node instanceof InternalNode internal) {
			node = internal.children.get(internal.children.size() - 1);
		}
		LeafNode leaf = (LeafNode) node;
		return leaf.keys.get(leaf.keys.size() - 1);
	}

	/**
	 * Associates the specified value with the specified key in this tree. If
	 * the tree previously contained a association for the key, the old value is
	 * replaced.
	 * 
	 * @param key
	 *            the key with which the specified value is to be associated
	 * @param value
	 *            the value to be associated with the specified key
	 */
	public void insert(K key, V value) {
		root.insertValue(key, value);
	}

	/**
	 * Removes the association for the specified key from this tree if present.
	 * 
	 * @param key
	 *            the key whose association is to be removed from the tree
	 */
	public void delete(K key) {
		root.deleteValue(key);
	}

	/**
	 * 按层（BFS）打印 B+ 树结构，每层一行，用于调试与答辩演示。
	 * 格式：{keys, {keys}, ...}\n{下一层}...
	 */
	public String toString() {
		Queue<List<Node>> queue = new LinkedList<List<Node>>();
		queue.add(Arrays.asList(root));
		StringBuilder sb = new StringBuilder();
		while (!queue.isEmpty()) {
			Queue<List<Node>> nextQueue = new LinkedList<List<Node>>();
			while (!queue.isEmpty()) {
				List<Node> nodes = queue.remove();
				sb.append('{');
				Iterator<Node> it = nodes.iterator();
				while (it.hasNext()) {
					Node node = it.next();
					sb.append(node.toString());
					if (it.hasNext())
						sb.append(", ");
					if (node instanceof BPlusTree.InternalNode)
						nextQueue.add(((InternalNode) node).children);
				}
				sb.append('}');
				if (!queue.isEmpty())
					sb.append(", ");
				else
					sb.append('\n');
			}
			queue = nextQueue;
		}

		return sb.toString();
	}

	/**
	 * B+ 树节点抽象基类（内部节点与叶子节点的公共接口）。
	 * 所有节点维护有序的 keys 列表，支持查找、插入、删除、分裂、合并及范围查询。
	 */
	private abstract class Node {
		/** 节点内的有序键列表（内部节点为路由键，叶子节点为索引键）。 */
		List<K> keys;

		int keyNumber() {
			return keys.size();
		}

		abstract V getValue(K key);

		abstract void deleteValue(K key);

		abstract void insertValue(K key, V value);

		abstract K getFirstLeafKey();

		abstract List<V> getRange(K key1, RangePolicy policy1, K key2,
				RangePolicy policy2);

		abstract List<Map.Entry<K, V>> getRangeEntries(K key1, RangePolicy policy1, K key2,
				RangePolicy policy2);

		abstract void merge(Node sibling);

		abstract Node split();

		abstract boolean isOverflow();

		abstract boolean isUnderflow();

		public String toString() {
			return keys.toString();
		}
	}

	/**
	 * 内部节点：仅存分隔键和子节点指针，不存实际数据值。
	 * 查找时通过 #getChild(K) 二分定位应下沉的子树；
	 * 插入/删除可能导致子节点 overflow/underflow，触发 split/merge 及根升级。
	 */
	private class InternalNode extends Node {
		/** 与 keys 对齐的子节点指针列表；children.size() == keys.size() + 1。 */
		List<Node> children;

		InternalNode() {
			this.keys = new ArrayList<K>();
			this.children = new ArrayList<Node>();
		}

		@Override
		V getValue(K key) {
			return getChild(key).getValue(key);
		}

		@Override
		void deleteValue(K key) {
			Node child = getChild(key);
			child.deleteValue(key);
			if (child.isUnderflow()) {
				Node childLeftSibling = getChildLeftSibling(key);
				Node childRightSibling = getChildRightSibling(key);
				Node left = childLeftSibling != null ? childLeftSibling : child;
				Node right = childLeftSibling != null ? child
						: childRightSibling;
				left.merge(right);
				deleteChild(right.getFirstLeafKey());
				if (left.isOverflow()) {
					Node sibling = left.split();
					insertChild(sibling.getFirstLeafKey(), sibling);
				}
				if (root.keyNumber() == 0)
					root = left;
			}
		}

		@Override
		void insertValue(K key, V value) {
			Node child = getChild(key);
			child.insertValue(key, value);
			if (child.isOverflow()) {
				Node sibling = child.split();
				insertChild(sibling.getFirstLeafKey(), sibling);
			}
			if (root.isOverflow()) {
				Node sibling = split();
				InternalNode newRoot = new InternalNode();
				newRoot.keys.add(sibling.getFirstLeafKey());
				newRoot.children.add(this);
				newRoot.children.add(sibling);
				root = newRoot;
			}
		}

		@Override
		K getFirstLeafKey() {
			return children.get(0).getFirstLeafKey();
		}

		@Override
		List<V> getRange(K key1, RangePolicy policy1, K key2,
				RangePolicy policy2) {
			return getChild(key1).getRange(key1, policy1, key2, policy2);
		}

		@Override
		List<Map.Entry<K, V>> getRangeEntries(K key1, RangePolicy policy1, K key2,
				RangePolicy policy2) {
			return getChild(key1).getRangeEntries(key1, policy1, key2, policy2);
		}

		@Override
		void merge(Node sibling) {
			@SuppressWarnings("unchecked")
			InternalNode node = (InternalNode) sibling;
			keys.add(node.getFirstLeafKey());
			keys.addAll(node.keys);
			children.addAll(node.children);

		}

		@Override
		Node split() {
			int from = keyNumber() / 2 + 1, to = keyNumber();
			InternalNode sibling = new InternalNode();
			sibling.keys.addAll(keys.subList(from, to));
			sibling.children.addAll(children.subList(from, to + 1));

			keys.subList(from - 1, to).clear();
			children.subList(from, to + 1).clear();

			return sibling;
		}

		@Override
		boolean isOverflow() {
			return children.size() > branchingFactor;
		}

		@Override
		boolean isUnderflow() {
			return children.size() < (branchingFactor + 1) / 2;
		}

		/**
		 * 根据查找键定位应下沉的子节点（内部节点的核心路由逻辑）。
		 * 使用二分查找：若 key 命中 keys[i]，则走 children[i+1]（右子树）；
		 * 否则走 -loc-1 位置的子指针。
		 */
		Node getChild(K key) {
			int loc = Collections.binarySearch(keys, key);
			int childIndex = loc >= 0 ? loc + 1 : -loc - 1;
			return children.get(childIndex);
		}

		void deleteChild(K key) {
			int loc = Collections.binarySearch(keys, key);
			if (loc >= 0) {
				keys.remove(loc);
				children.remove(loc + 1);
			}
		}

		void insertChild(K key, Node child) {
			int loc = Collections.binarySearch(keys, key);
			int childIndex = loc >= 0 ? loc + 1 : -loc - 1;
			if (loc >= 0) {
				children.set(childIndex, child);
			} else {
				keys.add(childIndex, key);
				children.add(childIndex + 1, child);
			}
		}

		Node getChildLeftSibling(K key) {
			int loc = Collections.binarySearch(keys, key);
			int childIndex = loc >= 0 ? loc + 1 : -loc - 1;
			if (childIndex > 0)
				return children.get(childIndex - 1);

			return null;
		}

		Node getChildRightSibling(K key) {
			int loc = Collections.binarySearch(keys, key);
			int childIndex = loc >= 0 ? loc + 1 : -loc - 1;
			if (childIndex < keyNumber())
				return children.get(childIndex + 1);

			return null;
		}
	}

	/**
	 * 叶子节点：存储 (key, value) 数据对，是 B+ 树中唯一持有实际值的节点。
	 * 所有叶子通过 next 指针形成有序链表，使范围扫描只需 O(k) 顺序遍历。
	 * 插入时若键已存在则覆盖 value（支持索引键更新）。
	 */
	private class LeafNode extends Node {
		/** 与 keys 一一对应的数据值列表（本引擎中为 RID）。 */
		List<V> values;
		/** 指向下一个叶子节点的链表指针，用于范围扫描。 */
		LeafNode next;

		LeafNode() {
			keys = new ArrayList<K>();
			values = new ArrayList<V>();
		}

		@Override
		V getValue(K key) {
			int loc = Collections.binarySearch(keys, key);
			return loc >= 0 ? values.get(loc) : null;
		}

		@Override
		void deleteValue(K key) {
			int loc = Collections.binarySearch(keys, key);
			if (loc >= 0) {
				keys.remove(loc);
				values.remove(loc);
			}
		}

		@Override
		void insertValue(K key, V value) {
			int loc = Collections.binarySearch(keys, key);
			int valueIndex = loc >= 0 ? loc : -loc - 1;
			if (loc >= 0) {
				values.set(valueIndex, value);
			} else {
				keys.add(valueIndex, key);
				values.add(valueIndex, value);
			}
			if (root.isOverflow()) {
				Node sibling = split();
				InternalNode newRoot = new InternalNode();
				newRoot.keys.add(sibling.getFirstLeafKey());
				newRoot.children.add(this);
				newRoot.children.add(sibling);
				root = newRoot;
			}
		}

		@Override
		K getFirstLeafKey() {
			return keys.get(0);
		}

		@Override
		List<V> getRange(K key1, RangePolicy policy1, K key2,
				RangePolicy policy2) {
			List<V> result = new LinkedList<V>();
			for (Map.Entry<K, V> entry : getRangeEntries(key1, policy1, key2, policy2)) {
				result.add(entry.getValue());
			}
			return result;
		}

		@Override
		List<Map.Entry<K, V>> getRangeEntries(K key1, RangePolicy policy1, K key2,
				RangePolicy policy2) {
			List<Map.Entry<K, V>> result = new LinkedList<>();
			LeafNode node = this;
			while (node != null) {
				Iterator<K> kIt = node.keys.iterator();
				Iterator<V> vIt = node.values.iterator();
				while (kIt.hasNext()) {
					K key = kIt.next();
					V value = vIt.next();
					int cmp1 = key.compareTo(key1);
					int cmp2 = key.compareTo(key2);
					if (((policy1 == RangePolicy.EXCLUSIVE && cmp1 > 0) || (policy1 == RangePolicy.INCLUSIVE && cmp1 >= 0))
							&& ((policy2 == RangePolicy.EXCLUSIVE && cmp2 < 0) || (policy2 == RangePolicy.INCLUSIVE && cmp2 <= 0))) {
						result.add(new AbstractMap.SimpleEntry<>(key, value));
					} else if ((policy2 == RangePolicy.EXCLUSIVE && cmp2 >= 0)
							|| (policy2 == RangePolicy.INCLUSIVE && cmp2 > 0)) {
						return result;
					}
				}
				node = node.next;
			}
			return result;
		}

		@Override
		void merge(Node sibling) {
			@SuppressWarnings("unchecked")
			LeafNode node = (LeafNode) sibling;
			keys.addAll(node.keys);
			values.addAll(node.values);
			next = node.next;
		}

		@Override
		Node split() {
			LeafNode sibling = new LeafNode();
			int from = (keyNumber() + 1) / 2, to = keyNumber();
			sibling.keys.addAll(keys.subList(from, to));
			sibling.values.addAll(values.subList(from, to));

			keys.subList(from, to).clear();
			values.subList(from, to).clear();

			sibling.next = next;
			next = sibling;
			return sibling;
		}

		@Override
		boolean isOverflow() {
			return values.size() > branchingFactor - 1;
		}

		@Override
		boolean isUnderflow() {
			return values.size() < branchingFactor / 2;
		}
	}
}